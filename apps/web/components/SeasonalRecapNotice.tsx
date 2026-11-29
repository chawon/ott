"use client";

import { Bell, ChevronRight, X } from "lucide-react";
import { useTranslations } from "next-intl";
import { useEffect, useRef, useState } from "react";
import { Link as IntlLink, usePathname } from "@/i18n/routing";
import { trackEvent } from "@/lib/analytics";
import {
  loadPersonalReport,
  type ReportSource,
} from "@/lib/personalReportSource";
import { isH1RecapVisible } from "@/lib/report";
import { useYearEndRecapClock } from "@/lib/useYearEndRecapClock";
import {
  isYearEndCampaign,
  YEAR_END_RECAP_KEY,
  yearEndRecapPeriod,
} from "@/lib/yearEndRecap";

type RecapKey = typeof YEAR_END_RECAP_KEY | "2026-H1";

function readDismissed(key: RecapKey) {
  try {
    return (
      window.localStorage.getItem(`ottline.recapNotice.dismissed.${key}`) ===
      "1"
    );
  } catch {
    return false;
  }
}

function markDismissed(key: RecapKey) {
  try {
    window.localStorage.setItem(`ottline.recapNotice.dismissed.${key}`, "1");
  } catch {
    // Ignore storage errors. The notice should never block navigation.
  }
}

export default function SeasonalRecapNotice() {
  const t = useTranslations("AppHeader");
  const year = useTranslations("YearEndRecap");
  const pathname = usePathname();
  const now = useYearEndRecapClock();
  const yearEnd = now && yearEndRecapPeriod(now);
  const recapKey: RecapKey | null = yearEnd
    ? YEAR_END_RECAP_KEY
    : now && isH1RecapVisible(now)
      ? "2026-H1"
      : null;
  const [recapMeta, setRecapMeta] = useState<{
    recapKey: RecapKey;
    totalLogs: number;
    posterCount: number;
    source: ReportSource;
    campaign: boolean;
  } | null>(null);
  const impressionTracked = useRef<RecapKey | null>(null);
  const isReportPage = pathname === "/me/report";
  const isAdminPage = pathname.startsWith("/admin");

  useEffect(() => {
    let cancelled = false;

    async function load() {
      if (
        !now ||
        !recapKey ||
        isReportPage ||
        isAdminPage ||
        readDismissed(recapKey)
      ) {
        setRecapMeta(null);
        return;
      }

      const yearEnd = recapKey === YEAR_END_RECAP_KEY;
      const campaign =
        yearEnd &&
        pathname === "/" &&
        isYearEndCampaign(window.location.search);
      const data = await loadPersonalReport(now).catch(() => null);
      if (cancelled || readDismissed(recapKey)) return;
      const recap = yearEnd ? data?.yearEndRecap : data?.report.seasonalRecap;
      if (!recap && !campaign) {
        setRecapMeta(null);
        return;
      }

      const meta = {
        recapKey,
        totalLogs: recap?.totalLogs ?? 0,
        posterCount: recap?.posters.length ?? 0,
        source: (yearEnd ? data?.yearEndSource : data?.source) ?? "local",
        campaign,
      };
      setRecapMeta(meta);

      if (impressionTracked.current !== recapKey) {
        impressionTracked.current = recapKey;
        void trackEvent(
          yearEnd
            ? "year_end_recap_notice_impression"
            : "h1_recap_notice_impression",
          meta,
        );
      }
    }

    void load();

    return () => {
      cancelled = true;
    };
  }, [isAdminPage, isReportPage, now, pathname, recapKey]);

  if (
    isAdminPage ||
    isReportPage ||
    !recapMeta ||
    recapMeta.recapKey !== recapKey
  )
    return null;

  function handleOpen() {
    if (!recapMeta) return;
    if (recapKey === "2026-H1") markDismissed(recapKey);
    setRecapMeta(null);
    void trackEvent(
      yearEnd ? "year_end_recap_notice_click" : "h1_recap_notice_click",
      recapMeta,
    );
  }

  function handleDismiss() {
    if (!recapMeta) return;
    markDismissed(recapMeta.recapKey);
    setRecapMeta(null);
    void trackEvent(
      yearEnd ? "year_end_recap_notice_dismiss" : "h1_recap_notice_dismiss",
      recapMeta,
    );
  }

  return (
    <div className="border-t border-border bg-card">
      <div className="mx-auto flex min-h-16 max-w-5xl items-center gap-2 px-4 py-3.5 text-sm leading-5 sm:gap-3 sm:py-3">
        <Bell
          aria-hidden="true"
          className="h-5 w-5 shrink-0 text-muted-foreground"
        />
        <div className="min-w-0 flex-1 font-semibold">
          {yearEnd
            ? year(recapMeta.totalLogs ? "noticeTitle" : "title")
            : t("h1RecapNoticeTitle")}
        </div>
        <IntlLink
          href={"/me/report#seasonal-recap" as "/me/report"}
          onClick={handleOpen}
          className="inline-flex min-h-10 shrink-0 items-center gap-1 rounded-lg border border-[#1E4D8C]/30 bg-card px-4 text-sm font-semibold text-[#1E4D8C] shadow-sm transition-colors hover:bg-ott-paper-strong focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#FF9933]/40 dark:border-border dark:text-foreground"
        >
          {yearEnd ? year("noticeAction") : t("h1RecapNoticeAction")}
          <ChevronRight aria-hidden="true" className="h-4 w-4" />
        </IntlLink>
        <button
          type="button"
          onClick={handleDismiss}
          className="inline-flex min-h-12 min-w-10 shrink-0 items-center justify-center rounded-lg text-muted-foreground hover:bg-muted focus-visible:outline-2 focus-visible:outline-primary"
          aria-label={
            yearEnd ? year("noticeDismiss") : t("h1RecapNoticeDismiss")
          }
        >
          <X className="h-4 w-4" />
        </button>
      </div>
    </div>
  );
}
