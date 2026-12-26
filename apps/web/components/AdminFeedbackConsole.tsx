"use client";

import { useLocale, useTranslations } from "next-intl";
import { useRouter, useSearchParams } from "next/navigation";
import { type FormEvent, useEffect, useRef, useState } from "react";

import { feedbackCategories, isFeedbackThreadId } from "@/lib/feedback";
import type { FeedbackCategory, FeedbackStatus, FeedbackThreadDetail, FeedbackThreadSummary } from "@/lib/types";
import { cn } from "@/lib/utils";

const filters = ["OPEN", "ALL", "ANSWERED", "CLOSED"] as const;
const countsKeys = { OPEN: "open", ALL: "all", ANSWERED: "answered", CLOSED: "closed" } as const;
const filterLabels = { OPEN: "filterOpen", ALL: "filterAll", ANSWERED: "filterAnswered", CLOSED: "filterClosed" } as const;
type Filter = (typeof filters)[number];
type ThreadPage = {
  items: FeedbackThreadSummary[];
  counts: Record<(typeof countsKeys)[Filter], number>;
  nextCursor: string | null;
};
type ListState = { query: string; page?: ThreadPage };
type DetailState = { threadId: string; detail?: FeedbackThreadDetail; missing?: boolean };
type ThreadAction = "reply" | "replyAndClose" | "close" | "reopen";
type Notice = { threadId: string; text: string; error?: boolean };

const panel = "min-w-0 rounded-lg border border-border bg-card p-3 sm:p-5";
const control = "min-h-12 rounded-lg border border-border bg-card px-3 text-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy disabled:opacity-50";
const primary = "min-h-12 rounded-lg bg-foreground px-4 text-sm font-semibold text-background focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy disabled:opacity-50";

class AdminFeedbackError extends Error {
  constructor(readonly status: number, readonly code?: string) {
    super("Admin feedback request failed");
  }

  get requiresAccess() {
    return this.status === 401 || this.status === 403;
  }
}

async function adminFetch<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`/admin/api/feedback${path}`, {
    ...init,
    headers: {
      Accept: "application/json",
      ...(init?.body ? { "Content-Type": "application/json" } : {}),
    },
    cache: "no-store",
    redirect: "manual",
  });
  const contentType = response.headers.get("content-type") ?? "";
  if (
    response.type === "opaqueredirect" ||
    (response.status >= 300 && response.status < 400) ||
    contentType.includes("text/html")
  ) {
    throw new AdminFeedbackError(401);
  }
  if (!response.ok) {
    const error = contentType.includes("application/json")
      ? await response.json().catch(() => null)
      : null;
    throw new AdminFeedbackError(response.status, error?.code);
  }
  return response.json() as Promise<T>;
}

function threadHref(search: string, threadId?: string) {
  const query = new URLSearchParams(search);
  query.delete("thread");
  if (threadId) query.set("thread", threadId);
  return query.size ? `/admin/feedback?${query}` : "/admin/feedback";
}

function formatDate(value: string, locale: string) {
  return new Date(value).toLocaleString(locale === "ko" ? "ko-KR" : "en-US", {
    timeZone: "Asia/Seoul", month: "short", day: "numeric", hour: "2-digit", minute: "2-digit",
  });
}

function openAge(updatedAt: string) {
  return Math.max(0, Math.floor((Date.now() - new Date(updatedAt).getTime()) / 3_600_000));
}

export default function AdminFeedbackConsole() {
  const t = useTranslations("AdminFeedback");
  const locale = useLocale();
  const params = useSearchParams();
  const router = useRouter();
  const ids = params.getAll("thread");
  const requested = ids.length > 0;
  const threadId = ids.length === 1 && isFeedbackThreadId(ids[0]) ? ids[0].toLowerCase() : null;
  const [filter, setFilter] = useState<Filter>("OPEN");
  const [category, setCategory] = useState<FeedbackCategory | "">("");
  const [search, setSearch] = useState("");
  const [appliedSearch, setAppliedSearch] = useState("");
  const [cursors, setCursors] = useState<string[]>([]);
  const [listRevision, setListRevision] = useState(0);
  const [detailRevision, setDetailRevision] = useState(0);
  const [list, setList] = useState<ListState | null>(null);
  const [detailState, setDetailState] = useState<DetailState | null>(null);
  const [drafts, setDrafts] = useState<Record<string, string>>({});
  const [notice, setNotice] = useState<Notice | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [accessExpired, setAccessExpired] = useState(false);
  const actionPending = useRef(false);
  const listHeading = useRef<HTMLHeadingElement>(null);
  const detailHeading = useRef<HTMLHeadingElement>(null);
  const focusAfterNavigation = useRef<"list" | "detail" | null>(null);

  const activeCursor = cursors.at(-1);
  const searchQuery = new URLSearchParams({ status: filter, limit: "50" });
  if (category) searchQuery.set("category", category);
  if (appliedSearch) searchQuery.set("q", appliedSearch);
  if (activeCursor) searchQuery.set("cursor", activeCursor);
  const query = searchQuery.toString();
  const currentList = list?.query === query ? list : null;
  const page = currentList?.page;
  const currentDetail = threadId && detailState?.threadId === threadId ? detailState : null;
  const detail = currentDetail?.detail;
  const body = (threadId && drafts[threadId]) || "";
  const detailLoading = !!threadId && !currentDetail;
  const notFound = requested && (!threadId || currentDetail?.missing);
  const currentNotice = notice?.threadId === threadId ? notice : null;

  useEffect(() => {
    if (accessExpired) return;
    const controller = new AbortController();
    adminFetch<ThreadPage>(`/threads/page?${query}`, { signal: controller.signal })
      .then((nextPage) => {
        if (!controller.signal.aborted) setList({ query, page: nextPage });
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        if (error instanceof AdminFeedbackError && error.requiresAccess) {
          setAccessExpired(true);
        } else {
          setList({ query });
        }
      });
    return () => controller.abort();
  }, [accessExpired, listRevision, query]);

  useEffect(() => {
    if (!threadId || accessExpired) return;
    const controller = new AbortController();
    adminFetch<FeedbackThreadDetail>(`/threads/${threadId}`, { signal: controller.signal })
      .then((next) => {
        if (controller.signal.aborted) return;
        setDetailState(next.id.toLowerCase() === threadId ? { threadId, detail: next } : { threadId });
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        if (error instanceof AdminFeedbackError && error.requiresAccess) setAccessExpired(true);
        else setDetailState({ threadId, missing: error instanceof AdminFeedbackError && error.status === 404 });
      });
    return () => controller.abort();
  }, [accessExpired, detailRevision, threadId]);

  useEffect(() => {
    if (focusAfterNavigation.current === "list" && !requested) {
      focusAfterNavigation.current = null;
      listHeading.current?.focus();
    } else if (focusAfterNavigation.current === "detail" && requested) {
      focusAfterNavigation.current = null;
      detailHeading.current?.focus();
    }
  }, [requested, threadId]);

  function navigate(nextThread?: string) {
    const href = threadHref(window.location.search, nextThread);
    if (href === window.location.pathname + window.location.search) return;
    focusAfterNavigation.current = nextThread ? "detail" : "list";
    setDetailState(null);
    setNotice(null);
    window.history.pushState(null, "", href);
  }

  function reload() {
    setList(null);
    setListRevision((revision) => revision + 1);
    if (threadId) {
      setDetailState(null);
      setDetailRevision((revision) => revision + 1);
    }
  }

  function applySearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setAppliedSearch(search.trim());
    setCursors([]);
  }

  function showAllThreads() {
    setFilter("ALL");
    setCategory("");
    setSearch("");
    setAppliedSearch("");
    setCursors([]);
    navigate();
  }

  async function mutate(action: ThreadAction) {
    if (!detail || !threadId || actionPending.current) return;
    const reply = action === "reply" || action === "replyAndClose";
    const close = action === "close" || action === "replyAndClose";
    const lastKnownMessageId = detail.messages.at(-1)?.id;
    if ((reply && !body.trim()) || (close && !lastKnownMessageId)) return;

    actionPending.current = true;
    setSubmitting(true);
    setNotice(null);
    const payload = reply
      ? { body: body.trim(), closeAfterReply: close, ...(close && { lastKnownMessageId }) }
      : close ? { status: "CLOSED", lastKnownMessageId } : { status: "OPEN" };

    try {
      const next = await adminFetch<FeedbackThreadDetail>(`/threads/${threadId}/${reply ? "reply" : "status"}`, {
        method: reply ? "POST" : "PATCH",
        body: JSON.stringify(payload),
      });
      if (next.id.toLowerCase() !== threadId) throw new AdminFeedbackError(502);
      if (reply) setDrafts((previous) => ({ ...previous, [threadId]: "" }));
      router.refresh();
      setListRevision((revision) => revision + 1);
      if (new URLSearchParams(window.location.search).get("thread")?.toLowerCase() === threadId) {
        setDetailState({ threadId, detail: next });
        setNotice({ threadId, text: t(close ? "closeSuccess" : reply ? "replySuccess" : "reopenSuccess") });
      }
    } catch (error: unknown) {
      if (error instanceof AdminFeedbackError && error.requiresAccess) {
        setAccessExpired(true);
      } else if (new URLSearchParams(window.location.search).get("thread")?.toLowerCase() === threadId) {
        if (error instanceof AdminFeedbackError && error.status === 409 && error.code === "feedback_new_message_arrived") {
          setDetailState(null);
          setDetailRevision((revision) => revision + 1);
          setListRevision((revision) => revision + 1);
          setNotice({ threadId, text: t("newMessageArrived"), error: true });
        } else if (error instanceof AdminFeedbackError && error.status === 404) {
          setDetailState({ threadId, missing: true });
        } else {
          setNotice({ threadId, text: t(reply ? "replyError" : "statusError"), error: true });
        }
      }
    } finally {
      actionPending.current = false;
      setSubmitting(false);
    }
  }

  if (accessExpired) {
    return (
      <div className="space-y-3">
        <h1 className="text-2xl font-bold">{t("title")}</h1>
        <p role="alert">{t("accessExpired")}</p>
        <a className={cn(control, "inline-flex items-center")} href={params.size ? `/admin/feedback?${params}` : "/admin/feedback"}>
          {t("authenticateAgain")}
        </a>
      </div>
    );
  }

  return (
    <div className="space-y-5">
      <h1 className="text-2xl font-bold tracking-tight">{t("title")}</h1>
      <div className="grid items-start gap-4 md:grid-cols-[minmax(16rem,1fr)_minmax(0,1.8fr)]">
        <section className={cn(panel, "space-y-4", requested && "hidden md:block")} aria-labelledby="feedback-list-heading">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 id="feedback-list-heading" ref={listHeading} tabIndex={-1} className="text-base font-semibold">
              {t("allThreads")}
            </h2>
            <button className={control} type="button" onClick={reload} disabled={submitting}>{t("refresh")}</button>
          </div>
          <div className="grid grid-cols-2 gap-2" aria-label={t("filterStatus")} role="group">
            {filters.map((option) => (
              <button
                key={option}
                type="button"
                aria-pressed={filter === option}
                disabled={submitting}
                onClick={() => { setFilter(option); setCursors([]); }}
                className={cn(control, filter === option && "border-brand-navy font-semibold text-brand-navy")}
              >
                {t(filterLabels[option])}{page && ` ${page.counts[countsKeys[option]]}`}
              </button>
            ))}
          </div>
          <form className="space-y-2" onSubmit={applySearch}>
            <label className="block space-y-1 text-sm font-medium">
              <span>{t("filterCategory")}</span>
              <select
                className={cn(control, "block w-full")}
                value={category}
                disabled={submitting}
                onChange={(event) => {
                  setCategory(event.target.value as FeedbackCategory | "");
                  setCursors([]);
                }}
              >
                <option value="">{t("allCategories")}</option>
                {feedbackCategories.map((value) => <option value={value} key={value}>{t(`category.${value}`)}</option>)}
              </select>
            </label>
            <label htmlFor="admin-feedback-search" className="block text-sm font-medium">{t("searchLabel")}</label>
            <div className="flex gap-2">
              <input
                className={cn(control, "min-w-0 flex-1")}
                id="admin-feedback-search"
                type="search"
                maxLength={120}
                value={search}
                onChange={(event) => setSearch(event.target.value)}
              />
              <button className={control} type="submit" disabled={submitting}>{t("search")}</button>
            </div>
          </form>
          {!currentList ? (
            <p role="status" className="text-sm text-muted-foreground">{t("loading")}</p>
          ) : !page ? (
            <p role="alert" className="text-sm">{t("loadError")}</p>
          ) : !page.items.length ? (
            <p className="text-sm text-muted-foreground">{t("empty")}</p>
          ) : (
            <ul className="space-y-2">
              {page.items.map((entry) => {
                const age = openAge(entry.updatedAt);
                return (
                  <li key={entry.id}>
                    <button
                      aria-current={entry.id.toLowerCase() === threadId ? "true" : undefined}
                      className={cn(control, "w-full space-y-1 py-2 text-left", entry.id.toLowerCase() === threadId && "border-brand-navy")}
                      disabled={submitting}
                      onClick={() => navigate(entry.id)}
                      type="button"
                    >
                      <span className="block text-xs text-muted-foreground">
                        {t(`category.${entry.category}`)} · {t(`status.${entry.status}`)}
                        {entry.status === "OPEN" && age >= 24 && ` · ${t("waitingHours", { count: age })}`}
                      </span>
                      <span className="block break-words font-semibold">{entry.subject || t("untitled")}</span>
                      <span className="line-clamp-2 break-words text-xs text-muted-foreground">{entry.lastMessagePreview || t("noMessages")}</span>
                      <time dateTime={entry.updatedAt} className="block text-xs text-muted-foreground">{formatDate(entry.updatedAt, locale)}</time>
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
          {page && (cursors.length > 0 || page.nextCursor) ? (
            <div className="flex flex-wrap items-center justify-between gap-2" role="group" aria-label={t("pagination")}>
              <button className={control} type="button" disabled={submitting || !cursors.length} onClick={() => {
                setCursors(cursors.slice(0, -1));
                listHeading.current?.focus();
              }}>{t("previousPage")}</button>
              <span className="text-sm" aria-live="polite">{t("pageNumber", { count: cursors.length + 1 })}</span>
              <button className={control} type="button" disabled={submitting || !page.nextCursor} onClick={() => {
                if (page.nextCursor) {
                  setCursors([...cursors, page.nextCursor]);
                  listHeading.current?.focus();
                }
              }}>{t("nextPage")}</button>
            </div>
          ) : null}
        </section>

        <section className={cn(panel, "space-y-4", !requested && "hidden md:block")} aria-labelledby="feedback-detail-heading">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 id="feedback-detail-heading" ref={detailHeading} tabIndex={-1} className="min-w-0 break-words text-lg font-semibold">
              {detail ? detail.subject || t("untitled") : t("detailTitle")}
            </h2>
            {requested && !notFound && (
              <button className={control} type="button" disabled={submitting} onClick={() => navigate()}>{t("backToList")}</button>
            )}
          </div>
          {currentNotice && <p role={currentNotice.error ? "alert" : "status"} className="text-sm">{currentNotice.text}</p>}
          {notFound ? (
            <div className="space-y-3">
              <p role="alert" className="text-sm">{t("requestedNotFound")}</p>
              <button type="button" className={control} onClick={showAllThreads}>{t("showAllThreads")}</button>
            </div>
          ) : detailLoading ? (
            <p role="status" className="text-sm text-muted-foreground">{t("loading")}</p>
          ) : requested && !detail ? (
            <div className="space-y-3">
              <p role="alert" className="text-sm">{t("loadDetailError")}</p>
              <button type="button" className={control} onClick={reload}>{t("refresh")}</button>
            </div>
          ) : detail ? (
            <>
              <div className="space-y-2 border-b border-border pb-3 text-sm">
                <p className="text-muted-foreground">
                  {t(`category.${detail.category}`)} · {filter !== "ALL" && detail.status !== filter
                    ? t("outsideFilter", { status: t(`status.${detail.status}`) })
                    : t(`status.${detail.status}`)}
                </p>
                {detail.closedAt && <p>{t("closedAt", { date: formatDate(detail.closedAt, locale) })}</p>}
                <dl className="grid grid-cols-2 gap-x-4 gap-y-2 text-xs">
                  {([
                    ["environmentPlatform", detail.clientPlatform],
                    ["environmentVersion", detail.appVersion],
                    ["environmentOs", detail.osFamily],
                    ["environmentLanguage", detail.locale],
                  ] as const).filter(([, value]) => !!value).map(([label, value]) => (
                    <div className="min-w-0 break-words" key={label}>
                      <dt className="text-muted-foreground">{t(label)}</dt><dd>{value}</dd>
                    </div>
                  ))}
                </dl>
              </div>
              <ol className="space-y-2">
                {detail.messages.map((message) => (
                  <li className="rounded-lg border border-border p-3" key={message.id}>
                    <div className="mb-1 flex flex-wrap items-center justify-between gap-2 text-xs">
                      <span className="font-semibold">{t(message.authorRole === "USER" ? "messageRoleUser" : "messageRoleAdmin")}</span>
                      <time className="text-muted-foreground" dateTime={message.createdAt}>{formatDate(message.createdAt, locale)}</time>
                    </div>
                    <p className="whitespace-pre-wrap break-words text-sm leading-6">{message.body}</p>
                  </li>
                ))}
              </ol>
              {detail.status === "CLOSED" ? (
                <button className={control} type="button" disabled={submitting} onClick={() => mutate("reopen")}>{t("reopen")}</button>
              ) : (
                <form className="space-y-3 border-t border-border pt-3" onSubmit={(event) => { event.preventDefault(); void mutate("reply"); }}>
                  <label className="block space-y-1 text-sm font-semibold">
                    <span>{t("replyTitle")}</span>
                    <textarea
                      className={cn(control, "block min-h-28 w-full py-2")}
                      maxLength={4000}
                      onChange={(event) => {
                        const value = event.target.value;
                        setDrafts((previous) => ({ ...previous, [detail.id.toLowerCase()]: value }));
                      }}
                      readOnly={submitting}
                      value={body}
                    />
                  </label>
                  <div className="grid gap-2 sm:flex sm:flex-wrap">
                    <button className={primary} type="submit" disabled={submitting || !body.trim()}>{t("replyAction")}</button>
                    <button className={control} type="button" disabled={submitting || !body.trim() || !detail.messages.length} onClick={() => mutate("replyAndClose")}>{t("replyAndClose")}</button>
                    <button className={control} type="button" disabled={submitting || !detail.messages.length} onClick={() => mutate("close")}>{t("close")}</button>
                  </div>
                </form>
              )}
            </>
          ) : (
            <p className="text-sm text-muted-foreground">{t("emptyDetail")}</p>
          )}
        </section>
      </div>
    </div>
  );
}
