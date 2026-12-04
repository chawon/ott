"use client";

import { Check, Copy } from "lucide-react";
import { useTranslations } from "next-intl";
import { useRef, useState } from "react";

import { trackEvent } from "@/lib/analytics";
import type { WatchLog } from "@/lib/types";
import { ratingDisplay, statusLabel } from "@/lib/utils";

import styles from "./AccountSpace.module.css";
import QuickLogAction from "./QuickLogAction";

type LocalRecords = "loading" | "ready" | "unavailable";

type CopyFeedback = {
  logs: readonly WatchLog[];
  includeContext: boolean;
  manualText: string | null;
};

export default function AiTimelineCopySection({
  logs,
  state,
}: {
  logs: readonly WatchLog[];
  state: LocalRecords;
}) {
  const t = useTranslations("AiTimelineCopy");
  const tCommon = useTranslations("Common");
  const tStatus = useTranslations("Status");
  const tQuick = useTranslations("QuickLogCard");
  const [includeContext, setIncludeContext] = useState(false);
  const [feedback, setFeedback] = useState<CopyFeedback | null>(null);
  const copying = useRef(false);

  const records = logs.filter((log) => !log.deletedAt && log.title?.name.trim());
  const result = feedback?.logs === logs && feedback.includeContext === includeContext
    ? feedback : null;
  const copied = result?.manualText === null;

  async function copyQuestion() {
    if (copying.current || records.length === 0) return;

    const lines = records.map(({ title, status, rating, note, place, occasion }) => {
      const basic = [
        title.name,
        tCommon(`typeLabels.${title.type}`),
        statusLabel(status, title.type, tStatus),
        rating && rating > 0 ? ratingDisplay(rating, title.type, tQuick)?.label : null,
      ];
      const optional = includeContext
        ? [
            place && t("place", { value: tCommon(`placeLabels.${place}`) }),
            occasion && t("occasion", { value: tCommon(`occasionLabels.${occasion}`) }),
            note?.trim() && t("note", { value: note.trim() }),
          ]
        : [];
      return "- " + [...basic, ...optional].filter(Boolean).join(" · ").replace(/\s+/g, " ").trim();
    });
    const text = [t("question"), "", ...lines].join("\n");

    copying.current = true;
    let manualText: string | null = null;
    try {
      await navigator.clipboard.writeText(text);
    } catch {
      manualText = text;
    } finally {
      copying.current = false;
    }
    setFeedback({ logs, includeContext, manualText });
    if (navigator.onLine) {
      void trackEvent("ai_prompt_copy", { success: manualText === null, includeContext });
    }
  }

  return (
    <section className={styles.panel} aria-labelledby="ai-timeline-copy-title">
      <h2 id="ai-timeline-copy-title">{t("title")}</h2>
      {state === "loading" ? (
        <p role="status">{t("loading")}</p>
      ) : state === "unavailable" ? (
        <p role="status">{t("unavailable")}</p>
      ) : records.length === 0 ? (
        <>
          <p>{t("empty")}</p>
          <div className={styles.actions}>
            <QuickLogAction className={styles.button} />
          </div>
        </>
      ) : (
        <>
          <p>{t("description")}</p>
          <label className={styles.copyOption}>
            <input
              type="checkbox"
              checked={includeContext}
              onChange={(event) => {
                setIncludeContext(event.currentTarget.checked);
                setFeedback(null);
              }}
            />
            {t("contextLabel")}
          </label>
          <button type="button" className={styles.button} onClick={() => void copyQuestion()}>
            {copied ? <Check aria-hidden="true" size={18} /> : <Copy aria-hidden="true" size={18} />}
            {t("action")}
          </button>
          <p className={styles.status} role="status">
            {copied ? t("copied") : result?.manualText ? t("copyFailed") : ""}
          </p>
          {result?.manualText && (
            <label className={styles.manualCopy}>
              {t("manualCopy")}
              <textarea value={result.manualText} readOnly rows={5} onFocus={(event) => event.currentTarget.select()} />
            </label>
          )}
        </>
      )}
    </section>
  );
}
