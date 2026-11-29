"use client";

import { Download, Share2 } from "lucide-react";
import Image from "next/image";
import { useLocale, useTranslations } from "next-intl";
import {
  useEffect,
  useEffectEvent,
  useId,
  useMemo,
  useRef,
  useState,
} from "react";
import { trackEvent } from "@/lib/analytics";
import type { LoadedReport, ReportSource } from "@/lib/personalReportSource";
import { downloadBlob, fetchShareCardBlob, shareBlob } from "@/lib/share";
import type { WatchLog } from "@/lib/types";
import {
  RECAP_MEDIA,
  summarizeYearEndLogs,
  YEAR_END_RECAP_KEY,
  yearEndRecordIssue,
  yearEndShareUrl,
  type YearEndRecap,
  type YearEndRecapPeriod,
} from "@/lib/yearEndRecap";
import {
  buildYearEndSharePayload,
  recapMoment,
  yearEndCoverUrl,
  type YearEndShareCardPayload,
  type YearEndStyle,
} from "@/lib/yearEndShare";
import QuickLogDialog from "./QuickLogDialog";

const control =
  "inline-flex min-h-12 items-center justify-center gap-2 rounded-lg border border-border px-4 py-2 text-sm font-semibold hover:bg-muted focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-primary";

function recapEventProperties(
  recap: YearEndRecap | null,
  source: ReportSource,
) {
  return {
    recapKey: YEAR_END_RECAP_KEY,
    source,
    totalLogs: recap?.totalLogs ?? 0,
    posterCount: recap?.posters.length ?? 0,
  };
}

function RecapCover({
  title,
  source,
}: {
  title: string;
  source: string | null;
}) {
  const [failed, setFailed] = useState<string | null>(null);
  return (
    <div className="flex aspect-[2/3] items-center justify-center overflow-hidden rounded-lg border border-border bg-muted">
      {source && source !== failed ? (
        <Image
          src={source}
          alt=""
          width={196}
          height={294}
          unoptimized
          loading="lazy"
          referrerPolicy="no-referrer"
          onError={() => setFailed(source)}
          className="size-full object-contain"
        />
      ) : (
        <span
          aria-hidden="true"
          className="line-clamp-4 px-2 text-center text-xs font-semibold sm:px-4 sm:text-base"
        >
          {title}
        </span>
      )}
    </div>
  );
}

const filename = "ottline-2026-recap.png";

function YearEndPreview({
  recap,
  source,
  onClose,
}: {
  recap: YearEndRecap;
  source: ReportSource;
  onClose: () => void;
}) {
  const t = useTranslations("YearEndRecap");
  const locale = useLocale();
  const name = useId();
  const heading = useRef<HTMLHeadingElement>(null);
  const [theme, setTheme] = useState<YearEndStyle>("film");
  const [includeMoment, setIncludeMoment] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState<{
    payload: YearEndShareCardPayload;
    attempt: number;
    image: { blob: Blob; url: string } | null;
  }>();
  const [sharing, setSharing] = useState(false);
  const [shareError, setShareError] = useState(false);
  const hasMoment = Boolean(recapMoment(recap));
  // A local save may be followed by an equivalent server report while the image is rendering.
  const serialized = JSON.stringify(
    buildYearEndSharePayload(recap, theme, includeMoment && hasMoment),
  );
  const payload = useMemo(
    () => JSON.parse(serialized) as YearEndShareCardPayload,
    [serialized],
  );
  const trackGeneration = useEffectEvent((card: YearEndShareCardPayload) => {
    void trackEvent("year_end_recap_card_generate", {
      ...recapEventProperties(recap, source),
      theme: card.theme,
      includeMoment: Boolean(card.moment),
    });
  });

  useEffect(() => {
    const frame = requestAnimationFrame(() => heading.current?.focus());
    return () => cancelAnimationFrame(frame);
  }, []);

  useEffect(() => {
    const abort = new AbortController();
    let url: string | undefined;

    fetchShareCardBlob(payload, { locale, signal: abort.signal }).then(
      (blob) => {
        if (abort.signal.aborted) return;
        url = URL.createObjectURL(blob);
        setResult({ payload, attempt, image: { blob, url } });
        trackGeneration(payload);
      },
      () => {
        if (!abort.signal.aborted) setResult({ payload, attempt, image: null });
      },
    );
    return () => {
      abort.abort();
      if (url) URL.revokeObjectURL(url);
    };
  }, [attempt, locale, payload]);

  const rendered =
    result?.payload === payload && result.attempt === attempt ? result : null;
  const image = rendered?.image;
  const canShare =
    image &&
    typeof navigator !== "undefined" &&
    typeof navigator.share === "function" &&
    navigator.canShare?.({
      files: [new File([image.blob], filename, { type: "image/png" })],
    });
  const properties = {
    ...recapEventProperties(recap, source),
    theme,
    includeMoment: Boolean(payload.moment),
  };

  async function shareImage(blob: Blob) {
    setShareError(false);
    setSharing(true);
    try {
      if (
        await shareBlob(
          blob,
          filename,
          t("title"),
          undefined,
          yearEndShareUrl(locale),
        )
      ) {
        void trackEvent("year_end_recap_card_web_share", properties);
      } else {
        setShareError(true);
      }
    } finally {
      setSharing(false);
    }
  }

  return (
    <section
      id="year-end-card-preview"
      aria-labelledby={`${name}-heading`}
      className="grid gap-6 border-t border-border p-5 sm:p-7 md:grid-cols-[1fr_minmax(0,19rem)]"
    >
      <div className="space-y-5">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3
            ref={heading}
            id={`${name}-heading`}
            tabIndex={-1}
            className="text-xl font-bold"
          >
            {t("preview")}
          </h3>
          <button type="button" className={control} onClick={onClose}>
            {t("closePreview")}
          </button>
        </div>
        <fieldset className="space-y-2">
          <legend className="text-sm font-semibold">{t("style")}</legend>
          <div className="grid gap-2 sm:grid-cols-2">
            {(["film", "postcard"] as const).map((style) => (
              <label
                key={style}
                className="flex min-h-12 cursor-pointer items-center gap-2 rounded-lg border border-border px-3 text-sm has-checked:bg-muted has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-primary"
              >
                <input
                  type="radio"
                  name={name}
                  value={style}
                  checked={theme === style}
                  className="size-4 accent-primary"
                  onChange={() => {
                    setShareError(false);
                    setTheme(style);
                  }}
                />
                {t(style)}
              </label>
            ))}
          </div>
        </fieldset>
        {hasMoment ? (
          <div>
            <label className="flex min-h-12 cursor-pointer items-center gap-2 text-sm font-medium">
              <input
                type="checkbox"
                className="size-4 accent-primary"
                checked={includeMoment}
                aria-describedby={`${name}-moment`}
                onChange={(event) => {
                  setShareError(false);
                  setIncludeMoment(event.target.checked);
                }}
              />
              {t("includeMoment")}
            </label>
            <p id={`${name}-moment`} className="text-sm text-muted-foreground">
              {t("momentHint")}
            </p>
          </div>
        ) : null}
        {image ? (
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              className={control}
              onClick={async () => {
                await downloadBlob(image.blob, filename);
                void trackEvent("year_end_recap_card_download", properties);
              }}
            >
              <Download size={18} aria-hidden="true" />
              {t("saveImage")}
            </button>
            {canShare ? (
              <button
                type="button"
                className={control}
                disabled={sharing}
                onClick={() => void shareImage(image.blob)}
              >
                <Share2 size={18} aria-hidden="true" />
                {t("shareImage")}
              </button>
            ) : null}
          </div>
        ) : null}
        {shareError ? (
          <p role="status" className="text-sm text-muted-foreground">
            {t("shareError")}
          </p>
        ) : null}
      </div>
      <div className="mx-auto flex aspect-[9/16] w-full max-w-xs items-center justify-center overflow-hidden rounded-lg bg-muted">
        {image ? (
          <Image
            src={image.url}
            alt={t("previewAlt", { style: t(theme) })}
            width={1080}
            height={1920}
            unoptimized
            className="size-full object-contain"
          />
        ) : (
          <div className="space-y-3 p-5 text-center">
            <p role="status" className="text-sm text-muted-foreground">
              {t(rendered ? "renderError" : "generating")}
            </p>
            {rendered ? (
              <button
                type="button"
                className={control}
                onClick={() => setAttempt(attempt + 1)}
              >
                {t("retry")}
              </button>
            ) : null}
          </div>
        )}
      </div>
    </section>
  );
}

export default function YearEndRecapSection({
  data,
  period,
  refresh,
}: {
  data: LoadedReport;
  period: YearEndRecapPeriod;
  refresh: () => void;
}) {
  const t = useTranslations("YearEndRecap");
  const quick = useTranslations("QuickLogCard");
  const [recordOpen, setRecordOpen] = useState(false);
  const [previewOpen, setPreviewOpen] = useState(false);
  const [optimistic, setOptimistic] = useState<{
    previous: LoadedReport;
    recap: YearEndRecap;
  } | null>(null);
  const [notice, setNotice] =
    useState<ReturnType<typeof yearEndRecordIssue>>(null);
  const previewButton = useRef<HTMLButtonElement>(null);
  const section = useRef<HTMLElement>(null);
  const summary = useRef<HTMLDivElement>(null);
  const impressionTracked = useRef(false);
  const pending = optimistic?.previous === data ? optimistic.recap : null;
  const recap = pending ?? data.yearEndRecap;
  const source = pending ? "local" : data.yearEndSource;
  const labels = {
    movie: quick("typeMovie"),
    series: quick("typeSeriesModern"),
    book: quick("typeBook"),
  };

  useEffect(() => {
    if (window.location.hash === "#seasonal-recap")
      section.current?.scrollIntoView();
  }, []);

  useEffect(() => {
    if (impressionTracked.current || !summary.current) return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (
          impressionTracked.current ||
          !entries.some((entry) => entry.isIntersecting)
        )
          return;
        impressionTracked.current = true;
        void trackEvent(
          "year_end_recap_impression",
          recapEventProperties(recap, source),
        );
        observer.disconnect();
      },
      { threshold: 0.15 },
    );
    observer.observe(summary.current);
    return () => observer.disconnect();
  }, [recap, source]);

  function handleRecordSaved(log: WatchLog) {
    const issue = yearEndRecordIssue(log, period);
    setNotice(issue);
    if (!issue) {
      const saved = summarizeYearEndLogs([log], period).recap;
      if (saved) {
        setOptimistic({ previous: data, recap: saved });
        setRecordOpen(false);
        setPreviewOpen(true);
        void trackEvent(
          "year_end_recap_first_record",
          recapEventProperties(saved, "local"),
        );
      }
    }
    refresh();
  }

  return (
    <section
      ref={section}
      id="seasonal-recap"
      aria-labelledby="year-end-heading"
      className="scroll-mt-36 rounded-lg border border-border bg-card shadow-sm"
    >
      <div
        ref={summary}
        className="grid items-center gap-6 p-5 sm:p-7 md:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]"
      >
        <div className="space-y-3">
          <p className="text-sm font-semibold text-muted-foreground">
            {t(period.isJanuary ? "januaryPeriod" : "decemberPeriod")}
          </p>
          <h2 id="year-end-heading" className="text-2xl font-bold">
            {t("title")}
          </h2>
          {recap ? (
            <>
              <p className="font-semibold">
                {t("count", { count: recap.totalLogs })}
              </p>
              <p className="text-sm text-muted-foreground">
                {recap.totalLogs === 1
                  ? t("oneRecord")
                  : RECAP_MEDIA.filter((type) => recap.typeCounts[type] > 0)
                      .map(
                        (type) => `${labels[type]} ${recap.typeCounts[type]}`,
                      )
                      .join(" · ")}
              </p>
              {previewOpen ? null : (
                <button
                  type="button"
                  ref={previewButton}
                  onClick={() => setPreviewOpen(true)}
                  className={control}
                >
                  {t("preview")}
                </button>
              )}
            </>
          ) : (
            <>
              <h3 className="text-lg font-semibold">{t("emptyTitle")}</h3>
              <p className="text-sm leading-6 text-muted-foreground">
                {t(
                  data.hasWishlist ? "wishlistDescription" : "emptyDescription",
                )}
              </p>
              {notice && !recordOpen ? (
                <p role="status" className="text-sm">
                  {t(notice)}
                </p>
              ) : null}
              <button
                type="button"
                onClick={() => setRecordOpen(true)}
                className={control}
              >
                {t("recordAction")}
              </button>
            </>
          )}
          {source === "local" ? (
            <p className="text-sm text-muted-foreground">{t("localNotice")}</p>
          ) : null}
        </div>
        {recap ? (
          <ul
            className={
              recap.posters.length === 1
                ? "mx-auto w-full max-w-[11rem]"
                : "grid w-full max-w-[27rem] grid-cols-3 gap-3 justify-self-center"
            }
          >
            {recap.posters.map((item) => (
              <li key={item.titleId} className="min-w-0">
                <RecapCover
                  title={item.title}
                  source={yearEndCoverUrl(item.posterUrl)}
                />
                <p className="mt-1.5 line-clamp-2 text-center text-xs font-medium sm:text-sm">
                  {item.title}
                </p>
              </li>
            ))}
          </ul>
        ) : null}
      </div>
      {previewOpen && recap ? (
        <YearEndPreview
          recap={recap}
          source={source}
          onClose={() => {
            setPreviewOpen(false);
            requestAnimationFrame(() => previewButton.current?.focus());
          }}
        />
      ) : null}
      <QuickLogDialog
        open={recordOpen}
        onOpenChange={setRecordOpen}
        onCreated={handleRecordSaved}
        yearEndPeriod={period}
      />
    </section>
  );
}
