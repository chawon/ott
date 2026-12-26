import { calendarPeriod, completedWindow, reportedWindow } from "@/lib/admin-analytics.mjs";

type Availability = "measured" | "partial_window" | "not_collected" | "not_estimable";
type Metric = {
  value: number | null;
  availability: Availability;
  collectedFrom?: string | null;
  reasonCode?: string | null;
  numerator?: number | null;
  denominator?: number | null;
};
type Metrics = Record<string, Metric>;
type Breakdown = { key: string; dimensions: Record<string, string>; metrics: Metrics };
type LaunchCard = {
  key: string;
  days: number;
  from: string;
  to: string;
  availability: Availability;
  collectedFrom?: string | null;
  metrics: Metrics;
  breakdowns: Record<string, Breakdown[]>;
};
export type AdminLaunches = { end: string; days: number; from: string; to: string; cards: LaunchCard[] };

const calendarMetrics = {
  entryActors: "달력 진입 노출 사용자",
  openActors: "달력 열기 사용자",
  monthChangeActors: "월 이동 사용자",
  daySelectActors: "날짜 선택 사용자",
  eligibleActors: "회상 대상 사용자",
  ineligibleActors: "회상 비대상 사용자",
  unknownActors: "회상 자격 미확인 사용자",
  recallImpressionActors: "회상 카드 노출 사용자",
  recallDetailActors: "회상 상세 열기 사용자",
};
const calendarFields = {
  entryActors: "calendarEntryActors",
  openActors: "calendarOpenActors",
  monthChangeActors: "calendarMonthChangeActors",
  daySelectActors: "calendarDaySelectActors",
  eligibleActors: "recallEligibleActors",
  ineligibleActors: "recallIneligibleActors",
  unknownActors: "recallUnknownActors",
  recallImpressionActors: "recallImpressionActors",
  recallDetailActors: "recallDetailOpenActors",
} as const;
export type AdminCalendarAnalytics = {
  from: string;
  to: string;
  nativePlatforms?: Breakdown[];
} & Record<(typeof calendarFields)[keyof typeof calendarFields], number>;

const cardDefinitions = {
  calendar: { title: "월간 달력·회상", metrics: calendarMetrics },
  story_ticket: {
    title: "이야기 티켓",
    metrics: {
      shareSheetActors: "공유 화면을 연 사용자",
      shareSheetSessions: "공유 화면을 연 세션",
      issueActors: "티켓을 발행한 사용자",
      shareActors: "티켓을 공유한 사용자",
      copyActors: "티켓을 복사한 사용자",
      recipientSessions: "수신 열람 세션",
      watchSessions: "감상처로 이동한 수신 세션",
      draftSessions: "초안을 연 수신 세션",
      saveSessions: "직접 저장한 수신 세션",
      firstSaveSessions: "첫 기록을 저장한 수신 세션",
      reachedSessions: "감상처 이동 또는 직접 저장 세션",
      recipientReachRate: "수신 후 감상처 이동·저장 비율",
    },
  },
  home: {
    title: "첫 기록과 아껴둔 이야기",
    metrics: {
      appOpenSessions: "앱 실행 세션",
      activeClients: "활성 클라이언트",
      activationImpressions: "첫 기록 안내 노출",
      firstSaveEvents: "첫 저장 이벤트",
      firstSaveActors: "첫 저장 사용자",
      firstSaveDbAccounts: "첫 기록을 저장한 계정",
      previousFirstSaveDbAccounts: "직전 같은 기간에 첫 기록을 저장한 계정",
      togetherEvents: "함께 진입 이벤트",
      wishlistClickEvents: "아껴둔 이야기 클릭",
      togetherRate: "함께 진입률",
      wishlistClickRate: "아껴둔 이야기 클릭률",
    },
  },
  first_book: {
    title: "첫 방문 책 표지",
    metrics: {
      bookTabSessions: "책 탭을 연 세션",
      togetherRailSessions: "함께 표지에서 초안을 연 세션",
      popularRailSessions: "인기 도서에서 초안을 연 세션",
      searchSessions: "직접 검색을 연 세션",
      firstBookSaveSessions: "첫 책 기록을 저장한 세션",
    },
  },
  store: {
    title: "기기별 앱 설치 안내",
    metrics: { impressionSessions: "스토어 안내 노출 세션", clickSessions: "스토어 이동 세션" },
  },
  ai: {
    title: "AI 복사·연결·위시리스트",
    metrics: {
      promptCopies: "AI 질문 복사",
      promptCopyRate: "AI 질문 복사율",
      oauthAccounts: "최초 승인 계정",
      oauthExistingRecordAccounts: "승인 당시 기록이 있던 계정",
      oauthNewEmptyAccounts: "승인 당시 기록이 없던 신규 계정",
      mcpReadAccounts: "MCP 조회 계정",
      mcpReturnAfter7DaysAccounts: "7일 이후 다시 조회한 계정",
      matureNewEmptyAccounts: "7일 관찰을 마친 신규 연결 계정",
      newEmptyFirstSaveWithin7DaysAccounts: "7일 내 첫 기록을 저장한 계정",
      newEmptyFirstSaveWithin7DaysRate: "7일 내 첫 기록 저장률",
      returnSessions: "위젯 귀환 세션",
      wishlistSavedAccounts: "AI에서 보고 싶은 작품을 담은 계정",
      wishlistReturnSessions: "위시리스트 안내에서 돌아온 세션",
    },
  },
  year_end_recap: {
    title: "2026 연말 결산",
    metrics: {
      impressionActors: "결산 노출 사용자",
      generateActors: "결산 카드를 만든 사용자",
      downloadActors: "결산 이미지를 저장한 사용자",
      shareActors: "결산 카드를 공유한 사용자",
      campaignSessions: "캠페인 유입 세션",
      campaignFirstSaveSessions: "캠페인에서 와서 첫 기록을 저장한 세션",
    },
  },
} satisfies Record<string, { title: string; metrics: Record<string, string> }>;
type CardKey = keyof typeof cardDefinitions;

const bucketLabels: Record<string, string> = {
  web: "Web 브라우저",
  pwa_web: "설치형 Web · PWA",
  pwa_unclassified: "분류 미확인 · PWA",
  android_twa: "Android 구 TWA",
  android_native: "Android 앱",
  twa_unclassified: "분류 미확인 · Android",
  ios_ipados_native: "iPhone·iPad 앱",
  ios_native: "iPhone·iPad 앱",
  macos_native: "macOS 앱",
  apple_unclassified: "분류 미확인 · Apple",
  windows_native: "Windows 앱",
};
const axisLabels: Record<string, string> = {
  platform: "플랫폼별",
  actionType: "감상처 이동 방식별",
  sourceRecordState: "함께 진입 위치와 기록 상태별",
  titleType: "작품 유형별",
  entryPoint: "진입 위치별",
  storePlacement: "스토어 안내 위치별",
  storeTargetDevice: "스토어 대상 기기별",
  promptContext: "복사 조건별",
  publicationPhase: "캠페인 공개 시점별",
};

const coverageReasons: Record<string, string> = {
  missing_independent_denominator: "전체 방문자 수를 별도로 수집하지 않아요.",
  empty_observed_denominator: "선택한 기간에 수집된 분모가 없어요.",
  native_collection_unconfirmed: "네이티브 앱의 수집을 아직 확인하지 못했어요.",
  oauth_approval_cohort_not_collected: "승인 당시의 기록 보유 여부를 수집하지 않아요.",
  mcp_read_activity_not_collected: "실제 MCP 조회와 재조회를 수집하지 않아요.",
  ai_wishlist_write_not_enabled: "AI 위시리스트 쓰기가 아직 활성화되지 않았어요.",
};

export function adminPlatformLabel(id: string) {
  return bucketLabels[id] ?? id;
}

const whole = new Intl.NumberFormat("ko-KR");
const percent = new Intl.NumberFormat("ko-KR", { style: "percent", maximumFractionDigits: 1 });
const surface = "min-w-0 space-y-3 rounded-lg border border-border bg-card p-4 sm:p-5";

function coverageText(coverage: Pick<Metric, "availability" | "collectedFrom">, days?: number) {
  if (coverage.availability === "not_collected") return "미측정 (수집 전)";
  if (coverage.availability === "not_estimable") return "추정 불가";
  if (coverage.availability === "partial_window") {
    return coverage.collectedFrom
      ? `부분 수집 · ${coverage.collectedFrom}부터${days === undefined ? "" : ` ${days}일분`}`
      : "부분 수집";
  }
  return null;
}

export function MetricValues({ metrics, labels }: { metrics: Metrics; labels: Record<string, string> }) {
  return (
    <dl className="grid grid-cols-2 gap-2">
      {Object.entries(labels).map(([id, label]) => {
        const metric = metrics[id];
        if (!metric) return null;
        const coverage = coverageText(metric);
        const hidden = metric.availability === "not_collected" || metric.availability === "not_estimable";
        const value = metric.value;
        const isRate = id.toLowerCase().endsWith("rate");
        const unit = id.endsWith("Actors") ? "명" : id.endsWith("Accounts") ? "개" : "건";
        const reason = metric.reasonCode && coverageReasons[metric.reasonCode];
        return (
          <div key={id} className="min-w-0 rounded-lg border border-border p-2.5" data-metric={id} data-availability={metric.availability}>
            <dt className="text-xs leading-5 text-muted-foreground">{label}</dt>
            <dd className="break-words text-base font-semibold tabular-nums">
              {hidden ? coverage : value == null ? "—" : isRate ? percent.format(value) : `${whole.format(value)}${unit}`}
            </dd>
            {isRate && !hidden && metric.numerator != null && metric.denominator != null && (
              <dd className="text-xs text-muted-foreground">
                {whole.format(metric.numerator)} / {whole.format(metric.denominator)}
              </dd>
            )}
            {coverage && !hidden && <dd className="text-xs text-muted-foreground">{coverage}</dd>}
            {hidden && reason && <dd className="text-xs text-muted-foreground">{reason}</dd>}
          </div>
        );
      })}
    </dl>
  );
}

function Breakdowns({ breakdowns, labels, showPlatforms = false }: {
  breakdowns: Record<string, Breakdown[]>;
  labels: Record<string, string>;
  showPlatforms?: boolean;
}) {
  return Object.entries(breakdowns).map(([axis, rows]) => rows.length > 0 && (
    <details key={axis} className="rounded-lg border border-border px-3" open={showPlatforms && axis === "platform"}>
      <summary className="cursor-pointer py-3 text-sm font-semibold">{axisLabels[axis] ?? axis}</summary>
      <div className="space-y-2 pb-3">
        {rows.map((row) => (
          <section className="space-y-1" key={row.key}>
            <h4 className="break-words text-sm">{Object.entries(row.dimensions).map(([name, value]) =>
              name === "platform" ? adminPlatformLabel(value) : value,
            ).join(" · ") || row.key}</h4>
            <MetricValues metrics={row.metrics} labels={labels} />
          </section>
        ))}
      </div>
    </details>
  ));
}

function CalendarCard({
  calendar,
  launch,
  end,
}: {
  calendar: AdminCalendarAnalytics | null;
  launch?: LaunchCard;
  end: string;
}) {
  const window = completedWindow(end, calendarPeriod);
  const observed = launch && reportedWindow(launch.from, launch.to);
  const coverage = launch && coverageText(launch, observed?.days);
  const metrics: Metrics = calendar
    ? Object.fromEntries(Object.entries(calendarFields).map(([id, field]) => [
        id, launch?.metrics[id] ?? { value: calendar[field], availability: "measured" },
      ]))
    : launch?.metrics ?? {};
  const breakdowns = calendar?.nativePlatforms ? { platform: calendar.nativePlatforms } : launch?.breakdowns ?? {};
  return (
    <article className={surface} data-release-card="calendar">
      <h3 className="font-semibold">{cardDefinitions.calendar.title}</h3>
      <p className="text-sm text-muted-foreground">{window.start} ~ {window.last} · KST 완료 28일 고정</p>
      {coverage && <p className="text-sm font-semibold">{coverage}</p>}
      {calendar || launch ? (
        <>
          <MetricValues metrics={metrics} labels={calendarMetrics} />
          <Breakdowns breakdowns={breakdowns} labels={calendarMetrics} showPlatforms />
          {!breakdowns.platform?.length && <p className="text-sm text-muted-foreground">네이티브 수집 상태를 확인할 수 없어요.</p>}
        </>
      ) : <p role="status" className="text-sm text-muted-foreground">달력·회상 집계를 불러오지 못했어요.</p>}
    </article>
  );
}

function ReleaseCard({ id, card }: { id: Exclude<CardKey, "calendar">; card?: LaunchCard }) {
  const definition = cardDefinitions[id];
  const labels: Record<string, string> = definition.metrics;
  const window = card && reportedWindow(card.from, card.to);
  const coverage = card && coverageText(card, window?.days);
  return (
    <article className={surface} data-release-card={id}>
      <div className="space-y-1">
        <h3 className="font-semibold">{definition.title}</h3>
        {window && <p className="text-sm text-muted-foreground">{window.start} ~ {window.last} · KST 완료 {window.days}일</p>}
        {coverage && <p className="text-sm font-semibold">{coverage}</p>}
      </div>
      {card ? (
        <>
          {id === "ai" && <p className="text-xs text-muted-foreground">외부 AI 활동은 기기 사용자 합계와 별도로 집계해요. 승인, 위젯 귀환, MCP 조회는 각각 다른 지표예요.</p>}
          <MetricValues metrics={card.metrics} labels={labels} />
          <Breakdowns breakdowns={card.breakdowns} labels={labels} />
        </>
      ) : <p className="text-sm text-muted-foreground">이 지표를 확인할 수 없어요.</p>}
    </article>
  );
}

export default function AdminLaunchBoard({
  calendar, launches, end, supported, periodLink,
}: {
  calendar: AdminCalendarAnalytics | null;
  launches: AdminLaunches | null;
  end: string;
  supported: boolean;
  periodLink: (period: number) => string;
}) {
  return (
    <section aria-labelledby="admin-launches-heading" className="space-y-3">
      <h2 id="admin-launches-heading" tabIndex={-1} className="scroll-mt-48 text-lg font-semibold">출시 기능 판정</h2>
      {!supported ? (
        <div className={surface}>
          <p className="text-sm">출시 기능 판정은 완료 14일·28일(보조 30일) 기준만 제공합니다.</p>
          <div className="flex flex-wrap gap-2">
            {[14, 28].map((period) => (
              <a className="inline-flex min-h-12 items-center rounded-lg border border-border px-3 text-sm font-medium" href={periodLink(period)} key={period}>
                완료 {period}일 보기
              </a>
            ))}
          </div>
        </div>
      ) : !launches && <p role="status" className="text-sm">출시 지표를 불러오지 못했어요.</p>}
      <div className="grid gap-3 xl:grid-cols-2">
        <CalendarCard calendar={calendar} launch={launches?.cards.find(({ key }) => key === "calendar")} end={end} />
        {launches && (Object.keys(cardDefinitions) as CardKey[]).filter((key) => key !== "calendar").map((key) => (
          <ReleaseCard key={key} id={key} card={launches.cards.find((card) => card.key === key)} />
        ))}
      </div>
    </section>
  );
}
