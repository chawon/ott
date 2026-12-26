import { Suspense } from "react";
import {
  AdminActivityOverview,
  AdminInfrastructure,
  AdminMigration,
  AdminOpenFeedback,
  AdminPlatformSummary,
  AdminReportDay,
  AdminReportTraffic,
} from "@/components/admin/AdminOverviewPanels";
import {
  adminAnalysisHref,
  completedReportSelection,
  migrationStatusSchema,
  readDailyReport,
  readOverviewActivity,
} from "@/lib/admin-overview.mjs";
import { readAdminJson } from "@/lib/admin-read";

type Selection = ReturnType<typeof completedReportSelection>;

async function OverviewData({ selection }: { selection: Selection }) {
  const { date, end, latestDate } = selection;
  const [rawReport, raw7, raw28, migrationResult] = await Promise.all([
    readAdminJson(`/internal/admin/report/daily?${new URLSearchParams({ date })}`),
    readAdminJson(`/internal/admin/analytics/overview?days=7&end=${end}`),
    readAdminJson(`/internal/admin/analytics/overview?days=28&end=${end}`),
    readAdminJson("/internal/admin/analytics/migration-status").then((data) => ({
      status: migrationStatusSchema.safeParse(data).data,
      fetchedAt: new Date().toISOString(),
    })),
  ]);
  const report = readDailyReport(rawReport, selection);
  const overview7 = readOverviewActivity(raw7, end, 7);
  const overview28 = readOverviewActivity(raw28, end, 28);

  return (
    <div className="space-y-5">
      <AdminActivityOverview date={date} end={end} isYesterday={date === latestDate} report={report}
        overview7={overview7} overview28={overview28} />
      <AdminReportDay date={date} report={report} />
      {report && <AdminReportTraffic report={report} />}
      <AdminPlatformSummary report={report} date={date} overview={overview28} end={end} />
      <div className="grid items-start gap-3 lg:grid-cols-2">
        <div className="min-w-0 space-y-3">
          <AdminOpenFeedback date={date} report={report} />
          <AdminInfrastructure date={date} report={report} />
        </div>
        <AdminMigration date={date} {...migrationResult} />
      </div>
    </div>
  );
}

const control = "inline-flex min-h-12 items-center justify-center rounded-lg border border-border bg-card px-3 text-sm font-semibold hover:bg-secondary";

export default async function AdminOverviewPage({
  searchParams,
}: {
  searchParams: Promise<{ date?: string | string[] }>;
}) {
  const selection = completedReportSelection((await searchParams).date);
  const { date, end, latestDate, invalid } = selection;

  return (
    <div className="space-y-5">
      <header className="space-y-1">
        <h1 className="text-2xl font-bold tracking-tight">개요</h1>
        <p className="text-sm text-muted-foreground">
          보고일 <time dateTime={date}>{date}</time> · 한국 시간 기준
        </p>
      </header>
      <section aria-label="일일 보고 날짜와 연결" className="space-y-3 rounded-lg border border-border bg-card p-4 sm:p-5">
        <form action="/admin" method="get" autoComplete="off" className="flex flex-wrap items-end gap-2">
          <label className="text-sm font-semibold">
            <span className="mb-1 block">보고일 (KST)</span>
            <input name="date" type="date" autoComplete="off" defaultValue={date} max={latestDate} required
              className="min-h-12 rounded-lg border border-border bg-card px-3 text-sm" />
          </label>
          <button type="submit" className={control}>보고 조회</button>
        </form>
        {invalid && (
          <p role="alert" className="text-sm">
            이미 끝난 날짜를 선택해 주세요. 가장 최근 완료일의 보고를 열었어요.
          </p>
        )}
        <nav aria-label="보고일 기준 분석" className="flex flex-wrap gap-2">
          <a className={control} href={adminAnalysisHref(end, 14, "admin-launches-heading")}>출시 판정 14일</a>
          <a className={control} href={adminAnalysisHref(end, 28, "admin-launches-heading")}>출시 판정 28일</a>
          <a className={control} href={adminAnalysisHref(end, 28, "record-retention")}>기록 정착·잔존</a>
        </nav>
      </section>
      <Suspense fallback={<p role="status" className="text-sm text-muted-foreground">보고와 현재 상태를 불러오는 중이에요.</p>}>
        <OverviewData selection={selection} />
      </Suspense>
    </div>
  );
}
