import type { ReactNode } from "react";
import type { z } from "zod";
import { reportedWindow } from "@/lib/admin-analytics.mjs";
import { formatKstSnapshotTime } from "@/lib/admin-report.mjs";
import type { retentionRate, retentionResponse } from "@/lib/admin-retention.mjs";

export type RetentionReport = z.infer<typeof retentionResponse>;
type Rate = z.infer<typeof retentionRate>;
type TableRow = { key: string; label: ReactNode; values: ReactNode[]; partial?: boolean };

const countFormat = new Intl.NumberFormat("ko-KR");
const decimalFormat = new Intl.NumberFormat("ko-KR", {
  minimumFractionDigits: 1,
  maximumFractionDigits: 1,
});
const sectionClass = "min-w-0 space-y-4 rounded-lg border border-border bg-card p-4 sm:p-5";

const titleLabels = { movie: "영화", series: "시리즈", book: "책" };
const depthLabels = { "1": "1편", "2_4": "2~4편", "5_9": "5~9편", "10_29": "10~29편", "30_plus": "30편 이상" };
const firstDayLabels = { single: "첫날 1편", batch_2_4: "첫날 2~4편", batch_5_plus: "첫날 5편 이상" };
const batchCompareLabels = { single: "첫날 1편", batch_2_plus: "첫날 2편 이상", batch_5_plus: "그중 첫날 5편 이상" };
const mixLabels = {
  movie_only: "영화 전용",
  series_only: "시리즈 전용",
  book_only: "책 전용",
  video_both: "영화와 시리즈",
  video_and_book: "영상과 책",
};

const limitationText: Record<RetentionReport["limitations"][number], string> = {
  retained_records_only: "서버에 남아 있는 기록과 수정 이력을 집계해요. 종료일 직전의 마지막 이력으로 당시 상태를 확인해요. 전체 이력이 없는 구 기록은 종료일 이전에 마지막으로 수정된 경우의 보유 상태만 사용해요. 종료일 이후에 처음 생긴 이력은 당시 상태를 확인할 수 없어요.",
  server_sync_required: "아직 서버에 동기화하지 않은 기록은 집계에서 빠져요. 여러 날 오프라인에서 작성한 기록을 한꺼번에 동기화하면 서버에 등록된 하루에 묶일 수 있어요.",
  historical_deletion_and_restore_limits: "단순 소프트 삭제의 경우 삭제 전 월말 보유에 기록을 포함해요. 삭제 후 같은 작품을 다시 저장하거나 기록이 병합·탈퇴로 완전히 삭제되면 과거 보유를 재구성하는 범위가 달라져요.",
  merged_history_origin_unavailable: "같은 작품을 병합해 대표 기록에 옮겨진 수정 이력은 대표 기록이 생성된 뒤의 작성자를 따로 구분할 수 없어요.",
  current_device_registrations: "일반 기기와 AI 기기 등록은 조회 시점의 상태예요. 기기 재연결로 등록 건수가 늘어날 수 있어요. 과거 AI 승인은 조회 종료일 이전 승인 이력으로 집계해요.",
};

const people = (value: number) => `${countFormat.format(value)}명`;
const records = (value: number) => `${countFormat.format(value)}건`;
const decimal = (value: number | null, unit: string) => value === null ? "—" : `${decimalFormat.format(value)}${unit}`;

function includedDates(from: string, to: string) {
  const period = reportedWindow(from, to);
  return period ? `${period.start} ~ ${period.last}` : "—";
}

function RateValue({ value, unit = "명" }: { value: Rate; unit?: "명" | "건" }) {
  const expression = value.availability === "measured" && value.rate !== null
    ? `${decimalFormat.format(value.rate)}%`
    : { measured: "—", empty: `대상 없음 (0${unit}) · —`, not_reached: "미도래", indeterminate: "판정 불가" }[value.availability];

  return (
    <span className="block min-w-0" data-availability={value.availability}>
      <span className="block font-medium">{expression}</span>
      <span className="block whitespace-nowrap text-xs text-muted-foreground tabular-nums">
        <span className="sr-only">분자 </span>{value.numerator === null ? "—" : countFormat.format(value.numerator)}
        <span aria-hidden="true"> / </span><span className="sr-only">, 분모 </span>{countFormat.format(value.denominator)}
      </span>
    </span>
  );
}

function MetricTable({
  title, firstColumn, columns, rows, width,
}: {
  title: string;
  firstColumn: string;
  columns: string[];
  rows: TableRow[];
  width?: string;
}) {
  return (
    <div className="min-w-0 space-y-2">
      <h4 className="text-sm font-semibold">{title}</h4>
      {rows.length === 0 ? <p className="text-sm text-muted-foreground">이 구간에 표시할 집계가 없어요.</p> : (
        <div
          className="relative max-w-full overflow-x-auto rounded-lg border border-border focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
          role="region"
          aria-label={title}
          tabIndex={width ? 0 : undefined}
        >
          <table className={`w-full border-collapse text-left text-sm ${width ?? ""}`}>
            <caption className="sr-only">{title}</caption>
            <thead className="bg-secondary">
              <tr>
                <th scope="col" className="px-3 py-2 font-semibold">{firstColumn}</th>
                {columns.map((column) =>
                  <th scope="col" className="px-3 py-2 font-semibold" key={column}>{column}</th>,
                )}
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.key} className={`border-t border-border align-top ${row.partial ? "bg-secondary" : ""}`}>
                  <th scope="row" className="px-3 py-2 font-medium">{row.label}</th>
                  {row.values.map((value, index) =>
                    <td key={columns[index]} className="px-3 py-2 tabular-nums">{value}</td>,
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}

function Summary({ items }: { items: { label: string; value: string }[] }) {
  return (
    <dl className="grid grid-cols-2 gap-2 sm:grid-cols-4">
      {items.map((item) => (
        <div key={item.label} className="min-w-0 rounded-lg border border-border bg-secondary px-3 py-2.5">
          <dt className="text-xs leading-5 text-muted-foreground">{item.label}</dt>
          <dd className="text-lg font-semibold tabular-nums">{item.value}</dd>
        </div>
      ))}
    </dl>
  );
}

function Holdings({ data }: { data: RetentionReport }) {
  const status = data.recordsByStatus;
  const connected = data.connectionSnapshot;
  const registered = formatKstSnapshotTime(connected.registeredAt);
  return (
    <section aria-labelledby="retention-holdings" data-retention-view="holdings" className={sectionClass}>
      <div>
        <h3 id="retention-holdings" className="text-base font-semibold">보유 기록과 연결</h3>
        <p className="text-sm text-muted-foreground">{data.window.end} KST 00:00 직전 보유 기준</p>
      </div>
      <Summary items={[
        { label: "기록 보유 계정", value: people(data.totalRecordedUsers) },
        { label: "보유 기록", value: records(data.totalActiveRecords) },
        { label: "5편 이상 보유", value: people(data.settled5PlusUsers) },
        { label: "계정당 기록 중앙값", value: decimal(data.medianRecordsPerUser, "편") },
      ]} />
      <div className="grid gap-4 lg:grid-cols-2">
        <MetricTable title="보유 편수 분포" firstColumn="계정당 보유 편수" columns={["계정", "보유 계정 중 비중"]}
          rows={data.depthBuckets.map((entry) => ({ key: entry.key, label: depthLabels[entry.key], values: [
            people(entry.users), <RateValue key="share" value={entry.share} />,
          ] }))} />
        <MetricTable title="종료일 기준 상태" firstColumn="기록 상태" columns={["기록 수"]} rows={[
          { key: "DONE", label: "봤어요 / 읽었어요", values: [records(status.DONE)] },
          { key: "IN_PROGRESS", label: "보는 중 / 읽는 중", values: [records(status.IN_PROGRESS)] },
          { key: "WISHLIST", label: "아껴둔 이야기", values: [records(status.WISHLIST)] },
          { key: "indeterminate", label: "상태 판정 불가", values: [records(status.indeterminateStatusRecords)] },
        ]} />
      </div>
      <MetricTable title="기기 등록과 AI 승인" firstColumn="지표" columns={["기준", "보유 계정 중 비중"]}
        width="min-w-[420px]" rows={[
          { key: "devices", label: "일반 기기 등록 2건 이상", values: [
            `현재 등록 · ${registered ?? "조회 시점"}`,
            <RateValue key="rate" value={connected.multiRegisteredDeviceUsers} />,
          ] },
          { key: "ai-device", label: "현재 AI 연결 등록", values: [
            `현재 등록 · ${registered ?? "조회 시점"}`,
            <RateValue key="rate" value={connected.currentAiRegisteredUsers} />,
          ] },
          { key: "approval", label: "과거 AI OAuth 승인 이력", values: [
            `종료일 (${formatKstSnapshotTime(connected.approvalBefore) ?? data.window.end}) 이전 승인`,
            <RateValue key="rate" value={connected.approvedAiOauthUsers} />,
          ] },
        ]} />
      <p className="text-xs text-muted-foreground">기기 재연결로 등록 건수가 늘어날 수 있어요.</p>
    </section>
  );
}

function Batches({ data }: { data: RetentionReport }) {
  const firstDay = data.firstDayBatch;
  const types = firstDay.batchTypeUsers;
  const period = data.periodBatch;
  return (
    <section aria-labelledby="retention-batches" data-retention-view="batches" className={sectionClass}>
      <div>
        <h3 id="retention-batches" className="text-base font-semibold">첫날과 기간 내 묶음 기록</h3>
        <p className="text-sm text-muted-foreground">
          {includedDates(data.window.from, data.window.to)} · KST 완료 {data.window.days}일
        </p>
      </div>
      <Summary items={[
        { label: "보존 기록 기준 첫 기록 계정", value: people(firstDay.cohortNewRecorders) },
        { label: "기간 내 신규 기록 계정", value: people(period.periodCreateUsers) },
        { label: "기간 내 신규 기록", value: records(period.periodCreatedRecords) },
      ]} />
      <div className="grid gap-4 lg:grid-cols-2">
        <MetricTable title="첫날 기록 분포" firstColumn="처음 기록한 날" columns={["계정", "첫 기록 계정 중 비중"]}
          rows={firstDay.buckets.map((entry) => ({ key: entry.key, label: firstDayLabels[entry.key], values: [
            people(entry.users), <RateValue key="share" value={entry.share} />,
          ] }))} />
        <MetricTable title="첫날 2편 이상 기록의 시작 상태" firstColumn="묶음의 시작 상태" columns={["계정"]} rows={[
          { key: "completed", label: "완주·완독 포함", values: [people(types.withCompleted)] },
          { key: "wishlist", label: "아껴둔 이야기 전용", values: [people(types.wishlistOnly)] },
          { key: "progress", label: "진행 중 조합", values: [people(types.inProgressWithoutDone)] },
          { key: "unknown", label: "시작 상태 판정 불가", values: [people(types.indeterminateBatchTypeUsers)] },
        ]} />
      </div>
      <MetricTable title="기간 내 하루 다건 기록" firstColumn="활동" columns={["비중"]} rows={[
        { key: "three", label: "하루 3편 이상 기록한 계정", values: [<RateValue key="rate" value={period.day3PlusUsers} />] },
        { key: "five", label: "하루 5편 이상 기록한 계정", values: [<RateValue key="rate" value={period.day5PlusUsers} />] },
        { key: "records", label: "하루 3편 이상 남긴 날의 기록", values: [
          <RateValue key="rate" value={period.recordsOn3PlusDays} unit="건" />,
        ] },
      ]} />
    </section>
  );
}

function MonthlyRetention({ data }: { data: RetentionReport }) {
  const steady = data.steadySummary;
  const partial = data.months.partialMonth;
  const eligible = data.months.m1EligibleCohortMonths;
  return (
    <section aria-labelledby="retention-monthly" data-retention-view="monthly" className={sectionClass}>
      <div className="space-y-1">
        <h3 id="retention-monthly" className="text-base font-semibold">월별 기록과 잔존</h3>
        <p className="text-sm text-muted-foreground">마지막 완료월 {data.months.anchorCompletedMonth}</p>
        {partial && (
          <p className="text-sm text-muted-foreground">
            {partial.month} 진행 중 · {includedDates(partial.from, partial.to)} · 월별 활동 참고
          </p>
        )}
      </div>
      <Summary items={[
        { label: "2개월 연속 기록", value: people(steady.consecutive2MonthsUsers) },
        { label: "3개월 이상 연속 기록", value: people(steady.consecutive3PlusMonthsUsers) },
        { label: "최근 완료 3개월 중 2개월 이상 기록", value: people(steady.steady2Of3MonthsUsers) },
      ]} />
      <MetricTable title="월별 기록 활동" firstColumn="KST 기록월"
        columns={["신규 기록", "수정 전용", "전체 활동", "첫 기록월", "다시 기록", "완주·완독 전환"]}
        width="min-w-[700px]"
        rows={data.monthlySeries.map((entry) => ({
          key: entry.month,
          label: entry.partial ? `${entry.month} · 진행 중` : entry.month,
          partial: entry.partial,
          values: [entry.createUsers, entry.progressOnlyUsers, entry.activeRecorders, entry.firstMonthRecorders,
            entry.returningRecorders, entry.completedTransitionUsers].map(people),
        }))} />
      <MetricTable title="보존 기록 기준 첫 기록월 잔존" firstColumn="첫 기록월"
        columns={["첫 달 (M0)", "다음 달 (M1)", "두 달 뒤 (M2)", "세 달 뒤 (M3)"]}
        width="min-w-[570px]"
        rows={data.cohortMatrix.map((entry) => ({
          key: entry.month,
          label: entry.month,
          values: [people(entry.m0Users),
            <RateValue key="m1" value={entry.m1} />,
            <RateValue key="m2" value={entry.m2} />,
            <RateValue key="m3" value={entry.m3} />,
          ],
        }))} />
      <div className="space-y-2">
        <MetricTable title="첫날 묶음 여부별 다음 달 잔존" firstColumn="첫날 보존 기록" columns={["다음 달 (M1)"]}
          rows={data.batchRetentionComparison.map((entry) => ({
            key: entry.key, label: batchCompareLabels[entry.key], values: [<RateValue key="m1" value={entry.m1} />],
          }))} />
        <p className="text-xs text-muted-foreground">
          M1 합산 첫 기록월 {eligible.length > 0 ? eligible.join(" · ") : "대상 없음"}
        </p>
      </div>
    </section>
  );
}

function Completion({ stage }: { stage: RetentionReport["completionPacing"][number]["inProgress"] }) {
  return (
    <>
      <RateValue value={stage.reach} unit="건" />
      <span className="block text-xs text-muted-foreground">중앙값 {decimal(stage.medianDaysToDone, "일")}</span>
    </>
  );
}

function Comparison({ data }: { data: RetentionReport }) {
  return (
    <section aria-labelledby="retention-comparison" data-retention-view="comparison" className={sectionClass}>
      <div className="space-y-1">
        <h3 id="retention-comparison" className="text-base font-semibold">완주·완독과 취향 조합 · 전체 매체 비교</h3>
        <p className="text-sm text-muted-foreground">매체 선택을 바꿔도 이 영역은 전체 매체를 비교해요.</p>
      </div>
      <MetricTable title="종료일 이전 첫 완주·완독" firstColumn="매체"
        columns={["진행 중에서 시작", "아껴둔 이야기에서 시작", "초기 이력 없음"]}
        width="min-w-[530px]" rows={data.completionPacing.map((entry) => ({
          key: entry.titleType, label: titleLabels[entry.titleType], values: [
            <Completion key="progress" stage={entry.inProgress} />,
            <Completion key="wishlist" stage={entry.wishlist} />,
            entry.indeterminateInitialHistoryRecords > 0
              ? `판정 불가 ${records(entry.indeterminateInitialHistoryRecords)}`
              : records(entry.indeterminateInitialHistoryRecords),
          ],
        }))} />
      <div className="space-y-2">
        <MetricTable title="취향 조합별 보유와 잔존" firstColumn="보유한 매체 조합"
          columns={["조회 종료일 직전 보유", "직전 완료월 유지율", "첫 기록월 다음 달 잔존 (M1)"]}
          width="min-w-[650px]" rows={data.genreMixComparison.map((entry) => ({
            key: entry.key, label: mixLabels[entry.key], values: [
              <div key="holdings" className="space-y-0.5">
                <p className="font-medium">{people(entry.currentHoldings.users)}</p>
                <RateValue value={entry.currentHoldings.share} />
                <p className="text-xs text-muted-foreground">
                  1인당 중앙값 {decimal(entry.currentHoldings.medianRecordsPerUser, "편")}
                  {" · 평균 "}{decimal(entry.currentHoldings.averageRecordsPerUser, "편")}
                </p>
              </div>,
              <RateValue key="previous" value={entry.priorToLastMonthRetention} />,
              <RateValue key="next" value={entry.firstMonthToM1Retention} />,
            ],
          }))} />
        <p className="text-xs leading-5 text-muted-foreground">
          직전 완료월 유지율은 앞 완료월 말의 조합과 활동 계정을 기준으로 해요.
          다음 달 잔존은 각 계정의 첫 기록월 말 조합을 기준으로 해요.
        </p>
      </div>
      <MetricTable title="조회 기준 보유자의 첫 기록 매체" firstColumn="첫 기록 매체"
        columns={["계정", "전체 보유 계정 중 비중", "다른 매체도 보유"]}
        width="min-w-[460px]" rows={data.entryGenreBreakdown.map((entry) => ({
          key: entry.titleType, label: titleLabels[entry.titleType], values: [
            people(entry.users),
            <RateValue key="share" value={entry.share} />,
            people(entry.expandedToOtherGenreUsers),
          ],
        }))} />
    </section>
  );
}

export default function AdminRetentionTables({ data }: { data: RetentionReport }) {
  return (
    <div className="min-w-0 space-y-3">
      <Holdings data={data} />
      <Batches data={data} />
      <MonthlyRetention data={data} />
      <Comparison data={data} />
      {data.limitations.length > 0 && (
        <details className="rounded-lg border border-border bg-card px-4">
          <summary className="min-h-12 cursor-pointer py-3.5 text-sm font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy">
            집계 기준과 한계
          </summary>
          <ul className="list-disc space-y-2 pb-4 pl-4 text-sm leading-6 text-muted-foreground">
            {data.limitations.map((code) => <li key={code}>{limitationText[code]}</li>)}
          </ul>
        </details>
      )}
    </div>
  );
}
