import type { ReactNode } from "react";
import type { z } from "zod";
import { getTranslations } from "next-intl/server";
import { adminPlatformLabel, MetricValues } from "./AdminLaunchBoard";
import { completedWindow, reportedWindow } from "@/lib/admin-analytics.mjs";
import {
  adminAnalysisHref,
  migrationParticipation,
  type adminActivitySummarySchema,
  type dailyReportSchema,
  type migrationStatusSchema,
} from "@/lib/admin-overview.mjs";
import { formatKstSnapshotTime, resolveCloudflareVisits } from "@/lib/admin-report.mjs";

export type DailyReport = z.infer<typeof dailyReportSchema>;
export type OverviewActivity = z.infer<typeof adminActivitySummarySchema>;
export type MigrationStatus = z.infer<typeof migrationStatusSchema>;

const countFormat = new Intl.NumberFormat("ko-KR");
const decimalFormat = new Intl.NumberFormat("ko-KR", { maximumFractionDigits: 1 });
const changeFormat = new Intl.NumberFormat("ko-KR", { maximumFractionDigits: 1, signDisplay: "exceptZero" });
const percentFormat = new Intl.NumberFormat("ko-KR", { maximumFractionDigits: 1, minimumFractionDigits: 1 });
const surface = "min-w-0 space-y-3 rounded-lg border border-border bg-card p-4 sm:p-5";
const textLink = "inline-flex min-h-12 items-center text-sm font-semibold text-brand-navy underline underline-offset-4";

function value(count: number | null | undefined, unit: string, format = countFormat) {
  return count == null ? "—" : `${format.format(count)}${unit}`;
}

function Metrics({ items }: { items: { label: string; value: ReactNode }[] }) {
  return (
    <dl className="grid grid-cols-2 gap-2 sm:gap-3">
      {items.map((item) => (
        <div className="min-w-0 rounded-lg border border-border bg-secondary px-3 py-2.5" key={item.label}>
          <dt className="text-xs leading-5 text-muted-foreground">{item.label}</dt>
          <dd className="mt-0.5 text-lg font-semibold tabular-nums">{item.value}</dd>
        </div>
      ))}
    </dl>
  );
}

function DetailsTable({
  label, columns, rows, width,
}: {
  label: string;
  columns: string[];
  rows: { label: string; values: ReactNode[] }[];
  width?: string;
}) {
  return (
    <div
      className="relative max-w-full overflow-x-auto rounded-lg border border-border focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
      role="region"
      aria-label={label}
      tabIndex={width ? 0 : undefined}
    >
      <table className={`w-full text-sm ${width ?? ""}`}>
        <caption className="sr-only">{label}</caption>
        <thead className="bg-secondary text-left">
          <tr>{columns.map((column) => <th className="px-3 py-2 font-semibold" scope="col" key={column}>{column}</th>)}</tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr className="border-t border-border align-top" key={row.label}>
              <th className="px-3 py-2 text-left font-medium" scope="row">{row.label}</th>
              {row.values.map((entry, index) => <td className="px-3 py-2 tabular-nums" key={columns[index + 1]}>{entry}</td>)}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function SnapshotTime({
  asOf, reportDate,
}: {
  asOf?: string;
  reportDate: string;
}) {
  const time = formatKstSnapshotTime(asOf);
  return (
    <p className="text-sm leading-6 text-muted-foreground">
      {time ? `조회 시점 현재 상태 · ${time} 기준` : "조회 시점 현재 상태 · 시각 미확인"}
      {" · "}선택한 보고일 {reportDate}
    </p>
  );
}

export function AdminActivityOverview({
  date, end, isYesterday, report, overview7, overview28,
}: {
  date: string;
  end: string;
  isYesterday: boolean;
  report: DailyReport | null;
  overview7: OverviewActivity | null;
  overview28: OverviewActivity | null;
}) {
  const daily = overview28?.daily?.find((entry) => entry.day === date);
  const todayFrom = formatKstSnapshotTime(overview28?.todayFrom);
  const todayTo = formatKstSnapshotTime(overview28?.todayTo);
  const hasToday = todayFrom && todayTo && todayFrom.slice(0, 10) === todayTo.slice(0, 10);
  const window7 = completedWindow(end, 7);
  const window28 = completedWindow(end, 28);
  const periods = [
    {
      label: "오늘 · 진행 중",
      timing: hasToday ? `${todayFrom} ~ ${todayTo.slice(11, 16)}` : "현재 구간 조회 시각 미확인",
      activity: hasToday ? overview28?.activity?.today : null,
    },
    { label: isYesterday ? "어제 · 보고일" : "선택한 보고일", timing: `${date} · KST 완료일`, activity: report?.internal?.activity ?? daily?.activity },
    { label: "완료 7일", timing: `${window7.start} ~ ${window7.last} · KST`, activity: overview7?.activity?.period },
    { label: "완료 28일", timing: `${window28.start} ~ ${window28.last} · KST`, activity: overview28?.activity?.period },
  ];

  return (
    <section className="min-w-0 space-y-3" aria-labelledby="admin-activity-heading">
      <h2 className="text-lg font-semibold" id="admin-activity-heading">활동 요약</h2>
      <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
        {periods.map((period) => (
          <article key={period.label} className={surface}>
            <div className="space-y-1">
              <h3 className="text-base font-semibold">{period.label}</h3>
              <p className="text-xs leading-5 text-muted-foreground">{period.timing}</p>
            </div>
            {period.activity ? (
              <Metrics items={[
                { label: "행동 사용자", value: value(period.activity.qualifiedActors, "명") },
                { label: "앱 실행 세션", value: value(period.activity.appOpenSessions, "회") },
              ]} />
            ) : <p className="text-sm text-muted-foreground">이 구간의 활동을 확인할 수 없어요.</p>}
          </article>
        ))}
      </div>
    </section>
  );
}

export function AdminReportDay({
  date, report,
}: {
  date: string;
  report: DailyReport | null;
}) {
  const activity = report?.internal?.activity;
  const reach = report?.internal?.reach;
  const internal = report?.internal;
  const average = report?.previous7Days?.average;
  const previous = report?.previous7Days && reportedWindow(report.previous7Days.from, report.previous7Days.to);
  const metrics = [
    { label: "행동 사용자", count: activity?.qualifiedActors, average: average?.qualifiedActors, unit: "명" },
    { label: "앱 실행 세션", count: activity?.appOpenSessions, average: average?.appOpenSessions, unit: "회" },
    { label: "첫 기록 사용자", count: reach?.firstLogCreateActors ?? internal?.firstLogCreateUsers, average: average?.firstLogCreateUsers, unit: "명" },
    { label: "기록 사용자", count: reach?.logCreateActors ?? internal?.logCreateUsers, average: average?.logCreateUsers, unit: "명" },
    { label: "신규 기록 수 (DB)", count: internal?.dbLogCreateCount, average: average?.dbLogCreateCount, unit: "건" },
    { label: "로그인·연결 (웹 신규 익명 포함)", count: reach?.loginActors ?? internal?.loginUsers, average: average?.loginUsers, unit: "명" },
  ];
  const rows = metrics.map((item) => ({
    label: item.label,
    values: [
      value(item.count, item.unit),
      value(item.average, item.unit, decimalFormat),
      value(item.count == null || item.average == null ? null : item.count - item.average, item.unit, changeFormat),
    ],
  }));

  return (
    <section className={surface} aria-labelledby="admin-daily-heading">
      <div className="space-y-1">
        <h2 className="text-lg font-semibold" id="admin-daily-heading">일일 운영 보고</h2>
        <p className="text-sm text-muted-foreground">{date} · KST 완료일</p>
      </div>
      {report ? (
        <>
          <Metrics items={[
            { label: "보고일에 접수된 문의", value: value(report.feedback?.createdOnDateCount, "건") },
            { label: "작품을 검색한 사용자", value: value(reach?.titleSearchActors ?? internal?.titleSearchUsers, "명") },
            { label: "작품을 선택한 사용자", value: value(reach?.titleSelectActors ?? internal?.titleSelectUsers, "명") },
            { label: "활성 클라이언트", value: value(activity?.activeClients, "개") },
          ]} />
          <h3 className="text-base font-semibold">핵심 활동과 직전 7일 평균</h3>
          <p className="text-xs leading-5 text-muted-foreground">
            {previous ? `비교 기간 ${previous.start} ~ ${previous.last} · KST 완료 7일` : "비교 기간의 평균을 확인할 수 없어요."}
          </p>
          <DetailsTable label="보고일 핵심 활동과 직전 7일 평균" columns={["지표", "보고일", "직전 7일 평균", "평균과 차이"]}
            rows={rows} width="min-w-[490px]" />
          <p className="text-xs leading-5 text-muted-foreground">앱 실행 원본 {value(activity?.rawAppOpenEvents, "건")} · 순수 기기 연결은 추정 불가</p>
        </>
      ) : (
        <p role="alert" className="text-sm text-muted-foreground">
          선택한 날짜의 일일 보고를 불러오지 못했어요. 날짜를 확인하고 다시 조회해 주세요.
        </p>
      )}
    </section>
  );
}

export async function AdminReportTraffic({ report }: { report: DailyReport }) {
  const t = await getTranslations({ locale: "ko", namespace: "Admin" });
  const cf = report.cloudflare;
  const ga = report.ga4;

  return (
    <div className="grid gap-3 md:grid-cols-2">
      <section className={surface} aria-labelledby="admin-cloudflare-heading">
        <h3 id="admin-cloudflare-heading" className="text-base font-semibold">{t("cloudflareTraffic")}</h3>
        <p className="text-sm text-muted-foreground">{t("cloudflareTrafficDesc")}</p>
        {cf && !cf.error ? (
          <Metrics items={[
            { label: t("requests"), value: value(cf.requests, "건") },
            { label: t("cloudflareVisits"), value: cf.visits === undefined && cf.uniqueVisitors === undefined ? "—" : value(resolveCloudflareVisits(cf), "회") },
            { label: t("pageViews"), value: value(cf.pageViews, "회") },
          ]} />
        ) : <p className="text-sm text-muted-foreground">Cloudflare 트래픽을 불러오지 못했어요.</p>}
      </section>
      <section className={surface} aria-labelledby="admin-ga4-heading">
        <h3 id="admin-ga4-heading" className="text-base font-semibold">{t("ga4Users")}</h3>
        <p className="text-sm text-muted-foreground">{t("ga4Provisional")}</p>
        {ga && !ga.error ? (
          <Metrics items={[
            { label: t("sessions"), value: value(ga.sessions, "회") },
            { label: t("ga4ActiveUsers"), value: value(ga.activeUsers, "명") },
            { label: t("pageViews"), value: value(ga.pageViews, "회") },
            { label: t("newUsers"), value: value(ga.newUsers, "명") },
          ]} />
        ) : <p className="text-sm text-muted-foreground">GA4 잠정 집계를 불러오지 못했어요.</p>}
        <a className={textLink} href="https://clarity.microsoft.com" target="_blank" rel="noreferrer">{t("clarityLink")}</a>
      </section>
    </div>
  );
}

export function AdminOpenFeedback({ date, report }: { date: string; report: DailyReport | null }) {
  const current = report?.currentStatus;

  return (
    <section className={surface} aria-labelledby="admin-feedback-status-heading">
      <h2 className="text-lg font-semibold" id="admin-feedback-status-heading">미답변 문의</h2>
      <SnapshotTime asOf={current?.asOf} reportDate={date} />
      {current ? (
        <Metrics items={[
          { label: "현재 미답변", value: value(current.openFeedbackCount, "건") },
          { label: "24시간 이상 대기", value: value(current.openFeedbackOver24hCount, "건") },
        ]} />
      ) : <p className="text-sm text-muted-foreground">현재 미답변 건수를 확인할 수 없어요.</p>}
      <a className={textLink} href="/admin/feedback">문의함 열기</a>
    </section>
  );
}

export function AdminInfrastructure({ date, report }: { date: string; report: DailyReport | null }) {
  const cluster = report?.kubernetes;
  const apiVersion = report?.currentStatus?.apiVersion;

  return (
    <section className={surface} aria-labelledby="admin-infrastructure-heading">
      <h2 className="text-lg font-semibold" id="admin-infrastructure-heading">인프라 상태</h2>
      <SnapshotTime asOf={report?.currentStatus?.asOf ?? report?.generatedAt} reportDate={date} />
      {apiVersion && <p className="text-sm text-muted-foreground">API 버전 <span className="font-mono wrap-anywhere">{apiVersion}</span></p>}
      {cluster && !cluster.error ? (
        cluster.pods.length ? (
          <ul className="space-y-2">
            {cluster.pods.map((pod) => (
              <li key={pod.name} className="grid gap-1 rounded-lg border border-border px-3 py-2 text-sm sm:grid-cols-[minmax(0,1fr)_auto]">
                <div className="min-w-0 space-y-1">
                  <p className="font-semibold wrap-anywhere">{pod.name}</p>
                  <p className="text-xs text-muted-foreground wrap-anywhere">
                    {pod.phase}{pod.imageTag && ` · 이미지 ${pod.imageTag}`}
                  </p>
                </div>
                {(pod.cpuUsage || pod.memoryUsage) && (
                  <p className="text-xs text-muted-foreground">CPU {pod.cpuUsage ?? "—"} · 메모리 {pod.memoryUsage ?? "—"}</p>
                )}
              </li>
            ))}
          </ul>
        ) : <p className="text-sm text-muted-foreground">조회된 Pod가 없어요.</p>
      ) : <p className="text-sm text-muted-foreground">현재 인프라 상태를 불러오지 못했어요.</p>}
    </section>
  );
}

export function AdminMigration({
  date, status, fetchedAt,
}: {
  date: string;
  status: MigrationStatus | undefined;
  fetchedAt: string;
}) {
  const rate = status ? migrationParticipation(status) : null;

  return (
    <section className={surface} aria-labelledby="admin-migration-heading">
      <h2 className="text-lg font-semibold" id="admin-migration-heading">사용자 기록 이전 현황</h2>
      <SnapshotTime asOf={status && (status.generatedAt ?? fetchedAt)} reportDate={date} />
      {status ? (
        <>
          <Metrics items={[
            { label: "이전 대상 계정", value: rate === null ? "대상 계정 없음 (0명)" : value(status.totalActiveUsers, "명") },
            { label: "이전 완료 계정", value: value(status.migratedUsers, "명") },
            { label: "이전 대기 계정", value: value(status.notMigratedUsers, "명") },
            { label: "이전율", value: value(rate, "%", percentFormat) },
          ]} />
          <div className="space-y-2">
            <h3 className="text-base font-semibold">최근 14일 · KST 일별 완료 건수</h3>
            <p className="text-xs leading-5 text-muted-foreground">
              같은 계정의 반복 완료와 대상 밖 계정의 완료도 일별 건수에 포함돼요.
            </p>
            {status.recentMigrations.length ? (
              <DetailsTable label="이전 완료 일별 건수" columns={["완료일", "완료 건수"]}
                rows={status.recentMigrations.map((row) => ({ label: row.date, values: [value(row.count, "건")] }))} />
            ) : <p className="text-sm text-muted-foreground">최근 14일간 이전 완료 건이 없어요.</p>}
          </div>
        </>
      ) : <p className="text-sm text-muted-foreground">현재 이전 현황을 불러오지 못했어요.</p>}
    </section>
  );
}

const dailyAiLabels = {
  promptCopies: "AI 질문 복사",
  oauthAccounts: "최초 승인 계정",
  mcpReadAccounts: "MCP 조회 계정",
  mcpReturnAfter7DaysAccounts: "7일 이후 다시 조회한 계정",
  returnSessions: "위젯 귀환 세션",
};

export function AdminPlatformSummary({
  report, date, overview, end,
}: {
  report: DailyReport | null;
  date: string;
  overview: OverviewActivity | null;
  end: string;
}) {
  const period = completedWindow(end, 28);
  const platforms = report?.resolvedPlatforms ?? overview?.resolvedPlatforms;
  const dailyAi = report?.aiActivity;

  return (
    <div className="grid items-start gap-3 lg:grid-cols-2">
      <section className={surface} aria-labelledby="admin-platform-summary-heading">
        <h2 className="text-lg font-semibold" id="admin-platform-summary-heading">기기 플랫폼별 활동</h2>
        <p className="text-sm text-muted-foreground">
          {report?.resolvedPlatforms ? `${date} · KST 완료일` : `${period.start} ~ ${period.last} · KST 완료 28일`}
        </p>
        {platforms?.length ? (
          <DetailsTable label="기기 플랫폼별 활동" columns={["플랫폼", "이벤트", "앱 실행 세션", "활성 클라이언트"]}
            width="min-w-[480px]" rows={platforms.map((row) => ({
              label: adminPlatformLabel(row.platform),
              values: [value(row.events, "건"), value(row.appOpenSessions, "회"), value(row.activeClients, "개")],
            }))} />
        ) : (
          <p className="text-sm text-muted-foreground">
            {platforms ? "이 구간에 집계된 플랫폼 활동이 없어요." : "플랫폼 활동을 확인할 수 없어요."}
          </p>
        )}
      </section>
      <section className={surface} aria-labelledby="admin-daily-ai-heading">
        <h2 className="text-lg font-semibold" id="admin-daily-ai-heading">AI 활동</h2>
        <p className="text-sm text-muted-foreground">{date} · KST 완료일 · 기기 집계와 별도</p>
        {dailyAi && Object.keys(dailyAi).length ? (
          <MetricValues metrics={dailyAi} labels={dailyAiLabels} />
        ) : <p className="text-sm text-muted-foreground">보고일의 AI 활동을 확인할 수 없어요.</p>}
        <a className={textLink} href={adminAnalysisHref(end, 28, "admin-launches-heading")}>기능별 활동과 AI 집계 보기</a>
      </section>
    </div>
  );
}
