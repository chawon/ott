"use client";

import { ArrowUpRight } from "lucide-react";
import Image from "next/image";
import { useEffect, useMemo, useRef, useState } from "react";
import QuickLogDialog from "@/components/QuickLogDialog";
import ShareBottomSheet from "@/components/ShareBottomSheet";
import { type TicketViewerRole, trackStoryTicketEvent } from "@/lib/analytics";
import { readStoryTicket } from "@/lib/story-ticket/client";
import { storyTicketCopy } from "@/lib/story-ticket/copy";
import { ticketDestination } from "@/lib/story-ticket/links";
import {
  type StoryTicket,
  type TicketLocale,
  ticketDraft,
} from "@/lib/story-ticket/model";
import { storyTicketViewer, trackTicketOpen } from "@/lib/story-ticket/viewer";
import type { TitleSearchItem, WatchLog } from "@/lib/types";
import TicketCard from "./TicketCard";
import styles from "./ticket.module.css";

type View =
  | { status: "loading" | "closed" | "offline" | "error" }
  | { status: "open"; ticket: StoryTicket; viewerRole: TicketViewerRole };
type Draft = {
  title: TitleSearchItem;
  status: "WISHLIST" | "DONE";
  viewerRole: TicketViewerRole;
};

export default function TicketReceiver({
  code,
  locale,
  initiallyClosed,
}: {
  code: string;
  locale: TicketLocale;
  initiallyClosed: boolean;
}) {
  const copy = storyTicketCopy[locale];
  const home = locale === "en" ? "/en" : "/";
  const [view, setView] = useState<View>({
    status: initiallyClosed ? "closed" : "loading",
  });
  const [retry, setRetry] = useState(0);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [shareLog, setShareLog] = useState<WatchLog | null>(null);
  const [saved, setSaved] = useState(false);
  const [draftError, setDraftError] = useState(false);
  const liveContent = useRef<HTMLDivElement>(null);

  // biome-ignore lint/correctness/useExhaustiveDependencies: A manual retry must revalidate the bearer link.
  useEffect(() => {
    if (initiallyClosed) return;
    let request: AbortController | undefined;
    function redact(next: "offline" | "loading") {
      request?.abort();
      // A suspended page can enter bfcache before React commits the update.
      if (liveContent.current) liveContent.current.hidden = true;
      setView({ status: next });
      setDraft(null);
    }
    async function refresh() {
      if (document.visibilityState !== "visible") return;
      redact(navigator.onLine ? "loading" : "offline");
      if (!navigator.onLine) return;
      const current = new AbortController();
      request = current;
      const timeout = window.setTimeout(() => {
        if (current.signal.aborted) return;
        current.abort();
        setView({ status: "error" });
      }, 6500);
      try {
        const [ticket, viewerRole] = await Promise.all([
          readStoryTicket(code, current.signal),
          storyTicketViewer(code),
        ]);
        if (current.signal.aborted) return;
        if (!ticket) {
          setView({ status: "closed" });
          return;
        }
        setView({ status: "open", ticket, viewerRole });
      } catch {
        if (!current.signal.aborted)
          setView({ status: navigator.onLine ? "error" : "offline" });
      } finally {
        window.clearTimeout(timeout);
      }
    }
    function visibility() {
      if (document.visibilityState === "visible") void refresh();
      else redact("loading");
    }
    function hide() {
      redact("loading");
    }
    function offline() {
      redact("offline");
    }
    function show(event: PageTransitionEvent) {
      if (event.persisted) void refresh();
    }

    void refresh();
    window.addEventListener("pagehide", hide);
    window.addEventListener("pageshow", show);
    window.addEventListener("offline", offline);
    window.addEventListener("online", refresh);
    document.addEventListener("visibilitychange", visibility);
    return () => {
      request?.abort();
      window.removeEventListener("pagehide", hide);
      window.removeEventListener("pageshow", show);
      window.removeEventListener("offline", offline);
      window.removeEventListener("online", refresh);
      document.removeEventListener("visibilitychange", visibility);
    };
  }, [code, initiallyClosed, retry]);

  useEffect(() => {
    if (view.status !== "open") return;
    if (liveContent.current) liveContent.current.hidden = false;
    void trackTicketOpen(locale, view.ticket.title.type, view.viewerRole);
  }, [locale, view]);

  const destination = useMemo(
    () =>
      view.status === "open" ? ticketDestination(view.ticket, locale) : null,
    [locale, view],
  );

  function openDraft(status: Draft["status"]) {
    if (view.status !== "open") return;
    setDraftError(false);
    try {
      const title = ticketDraft(view.ticket.title);
      setDraft({ title, status, viewerRole: view.viewerRole });
      void trackStoryTicketEvent(locale, {
        name: "story_ticket_draft_open",
        viewerRole: view.viewerRole,
        titleType: title.type,
        status,
      });
    } catch {
      setDraftError(true);
    }
  }

  const stateMessage = {
    loading: copy.waiting,
    closed: copy.closed,
    offline: copy.offline,
    error: copy.loadError,
  };

  return (
    <main className={styles.page}>
      <header className={styles.brand}>
        <a href={home} referrerPolicy="no-referrer">
          <Image
            src="/brand/v2/app-icon-48.png"
            width={32}
            height={32}
            alt=""
            unoptimized
          />
          {copy.home}
        </a>
        <span>{copy.title}</span>
      </header>
      {view.status === "open" && destination ? (
        <div ref={liveContent}>
          <TicketCard ticket={view.ticket} locale={locale} received />
          <div className={styles.actions}>
            {destination.platform ? (
              <a
                href={destination.url}
                className={styles.primary}
                target="_blank"
                rel="noopener noreferrer"
                referrerPolicy="no-referrer"
                onClick={() => {
                  void trackStoryTicketEvent(locale, {
                    name: "story_ticket_watch_click",
                    viewerRole: view.viewerRole,
                    titleType: view.ticket.title.type,
                    actionType: destination.kind,
                  });
                }}
              >
                {copy.watch(
                  destination.platform,
                  view.ticket.title.type === "book",
                )}
                <ArrowUpRight aria-hidden="true" size={17} />
              </a>
            ) : null}
            <button
              type="button"
              className={destination.platform ? styles.button : styles.primary}
              onClick={() => openDraft("WISHLIST")}
            >
              {copy.later(view.ticket.title.type === "book")}
            </button>
            <button
              type="button"
              className={styles.button}
              onClick={() => openDraft("DONE")}
            >
              {copy.done(view.ticket.title.type === "book")}
            </button>
            {!destination.platform ? (
              <a
                href={destination.url}
                className={styles.textButton}
                target="_blank"
                rel="noopener noreferrer"
                referrerPolicy="no-referrer"
                onClick={() => {
                  void trackStoryTicketEvent(locale, {
                    name: "story_ticket_watch_click",
                    viewerRole: view.viewerRole,
                    titleType: view.ticket.title.type,
                    actionType: destination.kind,
                  });
                }}
              >
                {copy.info}
                <ArrowUpRight aria-hidden="true" size={17} />
              </a>
            ) : null}
            {saved ? (
              <a
                href={`${home === "/" ? "" : home}/timeline`}
                className={styles.textButton}
                referrerPolicy="no-referrer"
              >
                {copy.timeline}
              </a>
            ) : null}
            {draftError ? <p role="alert">{copy.requestError}</p> : null}
          </div>
        </div>
      ) : view.status !== "open" ? (
        <div className={styles.message} aria-live="polite">
          <h1>{stateMessage[view.status]}</h1>
          {view.status === "error" || view.status === "offline" ? (
            <button
              type="button"
              className={styles.button}
              onClick={() => setRetry((value) => value + 1)}
            >
              {copy.retry}
            </button>
          ) : null}
        </div>
      ) : null}
      <footer className={styles.footer}>
        <a
          href={`${home === "/" ? "" : home}/feedback`}
          referrerPolicy="no-referrer"
        >
          {copy.support}
        </a>
      </footer>
      {draft ? (
        <QuickLogDialog
          open
          initialCatalogTitle={draft.title}
          initialContentType={draft.title.type === "book" ? "book" : "video"}
          highlightedStatus={draft.status}
          storyTicket={{ locale, viewerRole: draft.viewerRole }}
          onOpenChange={(open) => {
            if (!open) setDraft(null);
          }}
          onCreated={(log, options) => {
            setSaved(true);
            if (options?.shareCard) {
              setDraft(null);
              setShareLog(log);
            }
          }}
        />
      ) : null}
      {shareLog ? (
        <ShareBottomSheet
          open
          log={shareLog}
          onClose={() => setShareLog(null)}
        />
      ) : null}
    </main>
  );
}
