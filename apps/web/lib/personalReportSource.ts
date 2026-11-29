import { api } from "./api";
import {
  getUserId,
  listAllLogsLocal,
  listOutbox,
  outboxLogId,
} from "./localStore";
import {
  buildPersonalReport,
  isH1RecapVisible,
  type PersonalReport,
} from "./report";
import {
  summarizeYearEndLogs,
  YEAR_END_RECAP_KEY,
  yearEndRecapPeriod,
  yearEndRecordIssue,
  type YearEndRecap,
} from "./yearEndRecap";

export type ReportSource = "server" | "local";
export type LoadedReport = {
  report: PersonalReport;
  source: ReportSource;
  yearEndRecap: YearEndRecap | null;
  yearEndSource: ReportSource;
  hasWishlist: boolean;
};

export async function loadPersonalReport(now: Date): Promise<LoadedReport> {
  const period = yearEndRecapPeriod(now);
  const owner = getUserId();
  const path = period
    ? `/nalytic/me/report?recap=${YEAR_END_RECAP_KEY}`
    : "/nalytic/me/report";
  const serverRequest = api<PersonalReport>(path, {
    signal: AbortSignal.timeout(6_000),
  }).then((report) => {
    if (!report || owner !== getUserId())
      throw new Error("Report is unavailable");
    return report;
  });
  const localRequest = async () => {
    const [logs, outbox] = await Promise.all([
      listAllLogsLocal(),
      listOutbox(),
    ]);
    if (owner !== getUserId()) throw new Error("The active account changed");
    return { logs, outbox };
  };
  const [server, local] = await Promise.allSettled([
    serverRequest,
    period ? localRequest() : Promise.resolve(null),
  ]);
  const cached = local.status === "fulfilled" ? local.value : null;
  const serverReport = server.status === "fulfilled" ? server.value : null;
  const source: ReportSource = serverReport ? "server" : "local";
  const report =
    serverReport ??
    buildPersonalReport((cached ?? (await localRequest())).logs, now);

  let yearEndRecap: YearEndRecap | null = null;
  let yearEndSource = source;
  let hasWishlist = false;
  if (period) {
    const seasonal = serverReport?.seasonalRecap;
    const serverRecap =
      seasonal?.key === YEAR_END_RECAP_KEY &&
      seasonal.startDate === period.startDate &&
      seasonal.endDate === period.endDate
        ? seasonal
        : null;
    const summary = cached ? summarizeYearEndLogs(cached.logs, period) : null;
    const cachedIds = new Set(
      cached?.logs
        .filter((log) => !yearEndRecordIssue(log, period))
        .map((log) => log.id),
    );
    const hasPendingChanges = cached?.outbox.some(
      (item) =>
        (!item.userId || item.userId === owner) &&
        (item.type !== "create_log" || cachedIds.has(outboxLogId(item))),
    );
    hasWishlist = summary?.hasWishlist ?? false;

    if (summary && (hasPendingChanges || (!serverRecap && summary.recap))) {
      yearEndRecap = summary.recap;
      yearEndSource = "local";
    } else {
      yearEndRecap = serverRecap;
    }
  }

  return {
    source,
    yearEndRecap,
    yearEndSource,
    hasWishlist,
    report: {
      ...report,
      seasonalRecap:
        isH1RecapVisible(now) && report.seasonalRecap?.key === "2026-H1"
          ? report.seasonalRecap
          : null,
    },
  };
}
