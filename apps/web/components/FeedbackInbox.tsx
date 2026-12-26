"use client";

import { MailQuestion, MessagesSquare } from "lucide-react";
import { useLocale, useTranslations } from "next-intl";
import { useEffect, useRef, useState } from "react";
import {
  readAndroidAppContext,
  recordAndroidAppContextFromCurrentUrl,
} from "@/lib/androidAppContext";
import { feedbackDiagnostics } from "@/lib/analytics";
import { ApiError, apiForDevice, ensureAuthIds } from "@/lib/api";
import { feedbackCategories } from "@/lib/feedback";
import { type DeviceIdentity, isCurrentDevice, isDeviceDisconnectPending, subscribeToDeviceChanges } from "@/lib/localStore";
import type {
  CreateFeedbackThreadRequest,
  FeedbackCategory,
  FeedbackThreadDetail,
  FeedbackThreadSummary,
} from "@/lib/types";
import { cn, safeUUID } from "@/lib/utils";

export type FeedbackPreset = {
  source?: string;
  from?: string;
  category?: FeedbackCategory;
};

const androidTestSources = new Set(["android-alpha", "android-alpha-share"]);
const diagnosticMaxLength = 360;

function formatDate(value: string, locale: string) {
  return new Date(value).toLocaleString(locale === "ko" ? "ko-KR" : "en-US", {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function cleanDiagnosticValue(
  value: string | null | undefined,
  fallback = "unknown",
) {
  const normalized = value?.replace(/\s+/g, " ").trim();
  if (!normalized) return fallback;
  if (normalized.length <= diagnosticMaxLength) return normalized;
  return `${normalized.slice(0, diagnosticMaxLength)}...`;
}

function diagnosticEntryPath(value: string) {
  try {
    if (!value) return undefined;
    const url = new URL(value, window.location.origin);
    if (url.origin !== window.location.origin) return undefined;
    const match = /^\/(?:(ko|en)(?:\/|$))?(account|feedback|public|timeline|title|record)?(?:\/|$)/.exec(url.pathname);
    return match ? `/${[match[1], match[2]].filter(Boolean).join("/")}` : undefined;
  } catch {
    return undefined;
  }
}

function detectDisplayMode() {
  if (typeof window === "undefined") return "unknown";
  const referrer = document.referrer.toLowerCase();
  if (referrer.startsWith("android-app://")) return "twa";
  if (window.matchMedia?.("(display-mode: standalone)").matches) {
    return "standalone";
  }
  return "browser";
}

function buildAndroidDiagnosticBlock(
  preset: FeedbackPreset,
  locale: string,
  t: ReturnType<typeof useTranslations>,
) {
  const source = preset.source?.trim();
  if (!source || !androidTestSources.has(source)) return "";
  if (typeof window === "undefined") return "";

  const context =
    recordAndroidAppContextFromCurrentUrl() ?? readAndroidAppContext();
  const unknown = t("androidDiagnosticUnknown");
  const appVersion = context?.versionName
    ? context.versionCode
      ? `${context.versionName} (${context.versionCode})`
      : context.versionName
    : unknown;
  const currentPath = window.location.pathname;
  const entryPath = diagnosticEntryPath(preset.from || context?.launchPath || document.referrer);

  const lines = [
    t("androidDiagnosticTitle"),
    `${t("androidDiagnosticSource")}: ${cleanDiagnosticValue(source, unknown)}`,
    `${t("androidDiagnosticAppVersion")}: ${cleanDiagnosticValue(
      appVersion,
      unknown,
    )}`,
    `${t("androidDiagnosticEntryPath")}: ${cleanDiagnosticValue(
      entryPath,
      unknown,
    )}`,
    `${t("androidDiagnosticCurrentPath")}: ${cleanDiagnosticValue(
      currentPath,
      unknown,
    )}`,
    `${t("androidDiagnosticSharedEntry")}: ${t(
      source === "android-alpha-share"
        ? "androidDiagnosticYes"
        : "androidDiagnosticNo",
    )}`,
    `${t("androidDiagnosticDisplayMode")}: ${cleanDiagnosticValue(
      detectDisplayMode(),
      unknown,
    )}`,
    `${t("androidDiagnosticLocale")}: ${cleanDiagnosticValue(
      `${locale} / ${window.navigator.language || "unknown"}`,
      unknown,
    )}`,
    `${t("androidDiagnosticUserAgent")}: ${cleanDiagnosticValue(
      window.navigator.userAgent,
      unknown,
    )}`,
    `${t("androidDiagnosticRecordedAt")}: ${new Date().toISOString()}`,
  ];

  return lines.join("\n");
}

function appendAndroidDiagnostics(
  body: string,
  preset: FeedbackPreset,
  locale: string,
  t: ReturnType<typeof useTranslations>,
) {
  const diagnostics = buildAndroidDiagnosticBlock(preset, locale, t);
  if (!diagnostics || body.includes(t("androidDiagnosticTitle"))) {
    return body;
  }
  return `${body.trimEnd()}\n\n${diagnostics}`;
}

function resolvePreset(
  preset: FeedbackPreset,
  t: ReturnType<typeof useTranslations>,
) {
  const source = preset.source?.trim();
  const fallback =
    source === "android-alpha-share"
      ? {
          category: "BUG" as FeedbackCategory,
          subject: t("androidSharePresetSubject"),
          body: t("androidSharePresetBody"),
          notice: t("androidSharePresetNotice"),
        }
      : source === "android-alpha"
        ? {
            category: "IDEA" as FeedbackCategory,
            subject: t("androidPresetSubject"),
            body: t("androidPresetBody"),
            notice: t("androidPresetNotice"),
          }
        : null;

  if (!fallback && !preset.category) {
    return null;
  }

  return {
    category: preset.category ?? fallback?.category ?? "QUESTION",
    subject: fallback?.subject || "",
    body: fallback?.body || "",
    notice: fallback?.notice ?? null,
  };
}

type FollowUpState = {
  body: string;
  attempt?: { body: string; key: string };
  status?: "retry" | "closed" | "conflict" | "sent" | "received";
};
const blankFollowUp: FollowUpState = { body: "" };

export default function FeedbackInbox({ preset }: { preset?: FeedbackPreset }) {
  const t = useTranslations("Feedback");
  const locale = useLocale();
  const [threads, setThreads] = useState<FeedbackThreadSummary[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [detail, setDetail] = useState<FeedbackThreadDetail | null>(null);
  const [identity, setIdentity] = useState<DeviceIdentity | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState<string | null>(null);
  const [refreshDetail, setRefreshDetail] = useState(0);
  const [category, setCategory] = useState<FeedbackCategory>("QUESTION");
  const [subject, setSubject] = useState("");
  const [body, setBody] = useState("");
  const [diagnostics, setDiagnostics] = useState(false);
  const [followUps, setFollowUps] = useState<Record<string, FollowUpState>>({});
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState<"new" | "followUp" | null>(null);
  const [listError, setListError] = useState<string | null>(null);
  const [status, setStatus] = useState<{ text: string; error?: boolean } | null>(null);
  const [presetNotice, setPresetNotice] = useState<string | null>(null);
  const appliedPresetRef = useRef<string | null>(null);
  const owner = useRef<DeviceIdentity | null>(null);
  const activeThread = useRef<string | null>(null);
  const sending = useRef(false);
  const listRequest = useRef(0);
  const threadAttempt = useRef<{ fingerprint: string; key: string } | null>(null);
  const composeBody = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    const controller = new AbortController();
    const unsubscribe = subscribeToDeviceChanges(() => {
      if (!owner.current || (isCurrentDevice(owner.current) && !isDeviceDisconnectPending())) return;
      owner.current = null;
      activeThread.current = null;
      threadAttempt.current = null;
      setIdentity(null);
      setThreads([]);
      setSelectedId(null);
      setDetail(null);
      setDetailLoading(false);
      setDetailError(null);
      setListError(t("deviceChanged"));
      setFollowUps({});
      setSubject("");
      setBody("");
      setDiagnostics(false);
      setStatus(null);
      setPresetNotice(null);
    });

    async function bootstrap() {
      try {
        const { userId, deviceId } = await ensureAuthIds({ register: true });
        if (controller.signal.aborted) return;
        if (!userId || !deviceId) throw new Error("Feedback requires a device");
        const device = { userId, deviceId };
        owner.current = device;
        setIdentity(device);
        const next = await apiForDevice<FeedbackThreadSummary[]>("/feedback/threads", device, { signal: controller.signal });
        if (controller.signal.aborted || owner.current !== device) return;
        setThreads(next);
        activeThread.current = next[0]?.id ?? null;
        setSelectedId(activeThread.current);
      } catch {
        if (!controller.signal.aborted) setListError((previous) => previous ?? t("loadError"));
      } finally {
        if (!controller.signal.aborted) setLoading(false);
      }
    }

    void bootstrap();
    return () => {
      controller.abort();
      unsubscribe();
    };
  }, [t]);

  useEffect(() => {
    if (!selectedId || !identity) return;
    const controller = new AbortController();
    setDetailError(null);
    setDetailLoading(true);
    apiForDevice<FeedbackThreadDetail>(`/feedback/threads/${selectedId}`, identity, { signal: controller.signal })
      .then((next) => {
        if (controller.signal.aborted || activeThread.current !== selectedId) return;
        if (next.id !== selectedId) throw new Error("Unexpected feedback thread");
        setDetail(next);
        if (next.status !== "CLOSED") {
          setFollowUps((previous) => previous[selectedId]?.status === "closed"
            ? { ...previous, [selectedId]: { ...previous[selectedId], status: undefined } }
            : previous);
        }
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted || activeThread.current !== selectedId) return;
        if (error instanceof ApiError && error.status === 404) setDetail(null);
        setDetailError(t(error instanceof ApiError && error.status === 404 ? "threadUnavailable" : "loadDetailError"));
      })
      .finally(() => {
        if (!controller.signal.aborted && activeThread.current === selectedId) setDetailLoading(false);
      });
    return () => controller.abort();
  }, [identity, refreshDetail, selectedId, t]);

  useEffect(() => {
    if (!preset) return;
    const key = JSON.stringify(preset);
    if (appliedPresetRef.current === key) return;
    const next = resolvePreset(preset, t);
    if (!next) return;
    appliedPresetRef.current = key;
    setCategory(next.category);
    setSubject((previous) => previous || next.subject);
    setBody((previous) => previous || appendAndroidDiagnostics(next.body, preset, locale, t));
    setPresetNotice(next.notice);
  }, [locale, preset, t]);

  function openThread(id: string, nextDetail?: FeedbackThreadDetail) {
    if (activeThread.current === id && !nextDetail) return;
    activeThread.current = id;
    setSelectedId(id);
    setDetail(nextDetail ?? null);
    setDetailError(null);
  }

  function reloadThreads(device: DeviceIdentity) {
    const request = ++listRequest.current;
    void apiForDevice<FeedbackThreadSummary[]>("/feedback/threads", device)
      .then((next) => {
        if (owner.current === device && listRequest.current === request) {
          setThreads(next);
          setListError(null);
        }
      })
      .catch(() => {
        if (owner.current === device && listRequest.current === request) setListError(t("loadError"));
      });
  }

  async function submitThread() {
    const device = owner.current;
    if (!device || !body.trim() || sending.current) return;

    const payload: CreateFeedbackThreadRequest = {
      category,
      subject: subject.trim() || null,
      body: body.trim(),
      ...(diagnostics ? feedbackDiagnostics(locale) : {}),
    };
    const fingerprint = JSON.stringify(payload);
    if (threadAttempt.current?.fingerprint !== fingerprint) {
      threadAttempt.current = { fingerprint, key: safeUUID() };
    }
    sending.current = true;
    setSubmitting("new");
    setStatus(null);
    try {
      const next = await apiForDevice<FeedbackThreadDetail>("/feedback/threads", device, {
        method: "POST",
        body: JSON.stringify({ ...payload, clientThreadId: threadAttempt.current.key }),
      });
      if (owner.current !== device) return;
      threadAttempt.current = null;
      setCategory("QUESTION");
      setSubject("");
      setBody("");
      setDiagnostics(false);
      setPresetNotice(null);
      openThread(next.id, next);
      reloadThreads(device);
      setStatus({ text: t("createSuccess") });
    } catch (error: unknown) {
      if (owner.current !== device) return;
      const conflict = error instanceof ApiError && error.status === 409 && error.code === "feedback_idempotency_mismatch";
      if (conflict) threadAttempt.current = null;
      setStatus({ text: t(conflict ? "requestConflict" : "createError"), error: true });
    } finally {
      sending.current = false;
      setSubmitting(null);
    }
  }

  const current = detail?.id === selectedId ? detail : null;
  const followUp = selectedId ? followUps[selectedId] ?? blankFollowUp : blankFollowUp;
  const normalized = followUp.body.trim();
  const retrying = followUp.status === "retry" && followUp.attempt?.body === normalized;
  const showClosed = current?.status === "CLOSED" || followUp.status === "closed";
  const canSendFollowUp = !!current && !!identity && !detailError &&
    (!showClosed || retrying) && normalized.length > 0;

  async function submitFollowUp() {
    const device = owner.current;
    if (!device || !current || !canSendFollowUp || sending.current) return;
    const threadId = current.id;
    const attempt = followUp.attempt?.body === normalized
      ? followUp.attempt
      : { body: normalized, key: safeUUID() };
    sending.current = true;
    setSubmitting("followUp");
    setFollowUps((previous) => ({ ...previous, [threadId]: { body: followUp.body, attempt } }));
    try {
      const next = await apiForDevice<FeedbackThreadDetail>(`/feedback/threads/${threadId}/messages`, device, {
        method: "POST",
        body: JSON.stringify({ body: attempt.body, clientMessageId: attempt.key }),
      });
      if (owner.current !== device) return;
      if (next.id !== threadId) throw new Error("Unexpected feedback thread");
      setFollowUps((previous) => ({
        ...previous,
        [threadId]: { body: "", status: next.status === "CLOSED" ? "received" : "sent" },
      }));
      if (activeThread.current === threadId) setDetail(next);
      reloadThreads(device);
    } catch (error: unknown) {
      if (owner.current !== device) return;
      const code = error instanceof ApiError && error.status === 409 ? error.code : null;
      const closed = code === "feedback_thread_closed";
      const conflict = code === "feedback_idempotency_mismatch";
      setFollowUps((previous) => ({
        ...previous,
        [threadId]: {
          body: followUp.body,
          ...(!closed && !conflict && { attempt }),
          status: closed ? "closed" : conflict ? "conflict" : "retry",
        },
      }));
      if (error instanceof ApiError && error.status === 404 && activeThread.current === threadId) {
        setDetail(null);
        setDetailError(t("threadUnavailable"));
        reloadThreads(device);
      } else if (closed) {
        setRefreshDetail((count) => count + 1);
        reloadThreads(device);
      }
    } finally {
      sending.current = false;
      setSubmitting(null);
    }
  }

  function startNewThread() {
    if (followUp.status === "closed") setBody((previous) => previous.trim() ? previous : followUp.body);
    composeBody.current?.focus();
  }

  return (
    <div className="v2-secondary-page space-y-6" data-clarity-mask="True">
      <section className="space-y-2">
        <div className="flex items-center gap-2">
          <MailQuestion className="h-5 w-5" />
          <h1 className="text-2xl font-bold tracking-tight">{t("title")}</h1>
        </div>
        <p className="text-sm text-muted-foreground">{t("description")}</p>
      </section>

      <section className="rounded-lg border border-border bg-card p-4 sm:p-6">
        <div className="mb-4 flex items-center gap-2">
          <MessagesSquare className="h-4 w-4" />
          <h2 className="text-sm font-semibold">{t("newThreadTitle")}</h2>
        </div>

        {presetNotice ? (
          <div className="mb-4 rounded-xl border border-blue-200 bg-blue-50 px-4 py-3 text-xs font-medium text-blue-800 dark:border-blue-900/60 dark:bg-blue-950/30 dark:text-blue-200">
            {presetNotice}
          </div>
        ) : null}

        <div className="grid gap-3 md:grid-cols-[180px_minmax(0,1fr)]">
          <label className="space-y-1 text-sm">
            <span className="font-medium">{t("categoryLabel")}</span>
            <select
              value={category}
              disabled={!!submitting}
              onChange={(e) => setCategory(e.target.value as FeedbackCategory)}
              className="min-h-12 select-base w-full rounded-lg px-3 text-sm"
            >
              {feedbackCategories.map((value) => (
                <option key={value} value={value}>
                  {t(`category.${value}`)}
                </option>
              ))}
            </select>
          </label>

          <label className="space-y-1 text-sm">
            <span className="font-medium">{t("subjectLabel")}</span>
            <input
              value={subject}
              readOnly={!!submitting}
              onChange={(e) => setSubject(e.target.value)}
              placeholder={t("subjectPlaceholder")}
              className="min-h-12 w-full rounded-lg border border-border bg-card px-3 text-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
              maxLength={120}
            />
          </label>
        </div>

        <label className="mt-3 block space-y-1 text-sm">
          <span className="font-medium">{t("bodyLabel")}</span>
          <textarea
            ref={composeBody}
            value={body}
            readOnly={!!submitting}
            onChange={(e) => setBody(e.target.value)}
            placeholder={t("bodyPlaceholder")}
            className="min-h-36 w-full rounded-lg border border-border bg-card px-4 py-3 text-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
            maxLength={4000}
          />
        </label>

        <label className="mt-2 flex min-h-12 items-center gap-3 text-sm">
          <input
            type="checkbox"
            className="size-4 accent-brand-navy"
            checked={diagnostics}
            disabled={!!submitting}
            aria-describedby="feedback-diagnostics-hint"
            onChange={(event) => setDiagnostics(event.target.checked)}
          />
          <span>{t("addDiagnostics")}</span>
        </label>
        <p id="feedback-diagnostics-hint" className="text-xs text-muted-foreground">{t("diagnosticsHint")}</p>

        <div className="mt-4 flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
          <p className="text-xs text-muted-foreground">{t("createNotice")}</p>
          <button
            type="button"
            onClick={submitThread}
            disabled={!!submitting || !identity || loading || !body.trim()}
            className={cn(
              "inline-flex min-h-12 w-full items-center justify-center rounded-lg px-4 text-sm font-semibold md:w-auto md:min-w-36",
              "bg-foreground text-background focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy disabled:opacity-40",
            )}
          >
            {submitting === "new" ? t("submitting") : t("submitAction")}
          </button>
        </div>

        {status ? (
          <p role={status.error ? "alert" : "status"} className="mt-3 text-sm">{status.text}</p>
        ) : null}
      </section>

      <section className="grid gap-4 lg:grid-cols-[320px_minmax(0,1fr)]">
        <div className="min-w-0 rounded-lg border border-border bg-card p-4">
          <h2 className="mb-3 text-sm font-semibold">
            {t("myThreadsTitle")}
          </h2>
          {listError && <p role="alert" className="mb-3 text-sm">{listError}</p>}
          {loading ? (
            <p role="status" className="text-sm text-muted-foreground">{t("loading")}</p>
          ) : threads.length === 0 ? (
            !listError && <div className="rounded-lg border border-dashed border-border p-4 text-sm text-muted-foreground">
              {t("empty")}
            </div>
          ) : (
            <div className="space-y-2">
              {threads.map((thread) => (
                <button
                  key={thread.id}
                  type="button"
                  disabled={!!submitting}
                  aria-current={selectedId === thread.id ? "true" : undefined}
                  onClick={() => openThread(thread.id)}
                  className={cn(
                    "min-h-12 w-full rounded-lg border px-3 py-3 text-left focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy",
                    selectedId === thread.id
                      ? "border-brand-navy bg-secondary"
                      : "border-border hover:bg-muted/60",
                  )}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-semibold text-muted-foreground">
                      {t(`category.${thread.category}`)}
                    </span>
                    <span className="text-[11px] text-muted-foreground">
                      {t(`status.${thread.status}`)}
                    </span>
                  </div>
                  <div className="mt-1 line-clamp-1 break-words text-sm font-semibold text-foreground">
                    {thread.subject || t("untitled")}
                  </div>
                  <div className="mt-1 line-clamp-2 break-words text-xs text-muted-foreground">
                    {thread.lastMessagePreview || t("noMessages")}
                  </div>
                  <div className="mt-2 text-[11px] text-muted-foreground">
                    {formatDate(thread.updatedAt, locale)}
                  </div>
                </button>
              ))}
            </div>
          )}
        </div>

        <div className="min-w-0 rounded-lg border border-border bg-card p-4 sm:p-5">
          {detailError && <p role="alert" className="mb-3 text-sm">{detailError}</p>}
          {current ? (
            <div className="space-y-4">
              <header className="space-y-1 border-b border-border pb-4">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-xs font-semibold text-muted-foreground">
                    {t(`category.${current.category}`)}
                  </span>
                  <span className="text-xs text-muted-foreground">
                    {t(`status.${current.status}`)}
                  </span>
                </div>
                <h2 className="break-words text-lg font-semibold">{current.subject || t("untitled")}</h2>
                <div className="text-xs text-muted-foreground">
                  {t("updatedAt", {
                    date: formatDate(current.updatedAt, locale),
                  })}
                </div>
              </header>

              <div className="space-y-3">
                {current.messages.map((message) => {
                  const mine = message.authorRole === "USER";
                  return (
                    <article
                      key={message.id}
                      className={cn(
                        "rounded-lg border px-4 py-3",
                        mine
                          ? "border-border bg-secondary"
                          : "border-border bg-muted/30",
                      )}
                    >
                      <div className="mb-2 flex items-center justify-between gap-3">
                        <span className="text-xs font-semibold">
                          {mine ? t("messageRoleUser") : t("messageRoleAdmin")}
                        </span>
                        <span className="text-[11px] text-muted-foreground">
                          {formatDate(message.createdAt, locale)}
                        </span>
                      </div>
                      <p className="whitespace-pre-wrap break-words text-sm leading-6 text-foreground">
                        {message.body}
                      </p>
                    </article>
                  );
                })}
              </div>
              <div className="space-y-3 border-t border-border pt-3">
                {followUp.status === "sent" && <p role="status" className="text-sm">{t("followUpSent")}</p>}
                {followUp.status === "received" && <p role="status" className="text-sm">{t("followUpReceived")}</p>}
                {followUp.status === "retry" && <p role="alert" className="text-sm">{t("followUpRetry")}</p>}
                {followUp.status === "conflict" && <p role="alert" className="text-sm">{t("requestConflict")}</p>}
                {showClosed && (
                  <div className="space-y-2">
                    <p role={followUp.status === "closed" ? "alert" : undefined} className="text-sm">
                      {t(followUp.status === "closed" ? "followUpClosed" : "closedThread")}
                    </p>
                    <button
                      className="min-h-12 rounded-lg border border-border px-4 text-sm font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
                      disabled={!!submitting}
                      type="button"
                      onClick={startNewThread}
                    >
                      {t("startNewThread")}
                    </button>
                  </div>
                )}
                {(!showClosed || followUp.body.length > 0) && (
                  <form className="space-y-3" onSubmit={(event) => { event.preventDefault(); void submitFollowUp(); }}>
                    <label className="block space-y-1 text-sm font-semibold">
                      <span>{t("followUpTitle")}</span>
                      <textarea
                        className="block min-h-28 w-full rounded-lg border border-border bg-card p-3 text-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
                        maxLength={4000}
                        placeholder={t("followUpPlaceholder")}
                        readOnly={!!submitting || showClosed}
                        value={followUp.body}
                        onChange={(event) => {
                          const value = event.target.value;
                          setFollowUps((previous) => ({
                            ...previous,
                            [current.id]: { ...previous[current.id], body: value, status: undefined },
                          }));
                        }}
                      />
                    </label>
                    {(!showClosed || retrying) && (
                      <button
                        type="submit"
                        className="min-h-12 w-full rounded-lg bg-foreground px-4 text-sm font-semibold text-background focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy disabled:opacity-40 sm:w-auto"
                        disabled={!!submitting || !canSendFollowUp}
                      >
                        {t(submitting === "followUp" ? "followUpSending" : "followUpSend")}
                      </button>
                    )}
                  </form>
                )}
              </div>
            </div>
          ) : (
            !detailError && <div className="rounded-lg border border-dashed border-border p-4 text-sm text-muted-foreground" role={loading || detailLoading ? "status" : undefined}>
              {loading || detailLoading ? t("loading") : t("emptyDetail")}
            </div>
          )}
        </div>
      </section>
    </div>
  );
}
