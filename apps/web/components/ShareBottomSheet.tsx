"use client";

import { Download, Loader2, Share2, Ticket } from "lucide-react";
import { useLocale, useTranslations } from "next-intl";
import { useEffect, useMemo, useRef, useState } from "react";
import TicketPublisher from "@/components/story-ticket/TicketPublisher";
import ticketStyles from "@/components/story-ticket/ticket.module.css";
import {
  Sheet,
  SheetContent,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet";
import { avatarSrc, isPersonaKey, isProfileComplete } from "@/lib/profile";
import { trackStoryTicketEvent } from "@/lib/analytics";
import { downloadBlob, fetchShareCardBlob, shareBlob } from "@/lib/share";
import { storyTicketCopy } from "@/lib/story-ticket/copy";
import { eligibleForTicket } from "@/lib/story-ticket/model";
import type { WatchLog } from "@/lib/types";
import { useUserProfile } from "@/lib/useUserProfile";
import { cn, ratingDisplay, statusLabel } from "@/lib/utils";

export default function ShareBottomSheet({
  open,
  log,
  onClose,
}: {
  open: boolean;
  log: WatchLog | null;
  onClose: () => void;
}) {
  const tShare = useTranslations("ShareBottomSheet");
  const tStatus = useTranslations("Status");
  const tQuick = useTranslations("QuickLogCard");
  const locale = useLocale() === "en" ? "en" : "ko";
  const ticketCopy = storyTicketCopy[locale];
  const [ticketMode, setTicketMode] = useState(false);
  const ticketHeading = useRef<HTMLHeadingElement>(null);
  const trackedSheetLog = useRef<string | null>(null);
  const ticketEligible = log !== null && eligibleForTicket(log);
  const [showRatingLabel, setShowRatingLabel] = useState(true);
  const [showNote, setShowNote] = useState(true);
  const [showProfileSignature, setShowProfileSignature] = useState(false);
  const [format, setFormat] = useState<"story" | "feed">("story");
  const [busy, setBusy] = useState(false);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [shareCardBlob, setShareCardBlob] = useState<Blob | null>(null);
  const { profile } = useUserProfile();
  const profileComplete = isProfileComplete(profile);
  const previewAspect = format === "feed" ? "aspect-[4/5]" : "aspect-[9/16]";
  const sizeLabel =
    format === "feed" ? "1080×1350 (Feed)" : "1080×1920 (Story)";

  useEffect(() => {
    if (!open) {
      setTicketMode(false);
      trackedSheetLog.current = null;
      return;
    }
    if (log && ticketEligible && trackedSheetLog.current !== log.id) {
      trackedSheetLog.current = log.id;
      void trackStoryTicketEvent(locale, { name: "story_ticket_share_sheet_open", titleType: log.title.type, viewerRole: "sender_self" });
    }
  }, [locale, log, open, ticketEligible]);

  useEffect(() => {
    if (ticketMode) ticketHeading.current?.focus();
  }, [ticketMode]);

  useEffect(() => {
    if (!log) return;
    setShowRatingLabel(true);
    setShowNote(Boolean(log.note));
    setShowProfileSignature(false);
  }, [log]);

  useEffect(() => {
    if (!profileComplete) setShowProfileSignature(false);
  }, [profileComplete]);

  const payload = useMemo(() => {
    if (!log) return null;
    const date = new Date(log.watchedAt || log.createdAt);
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, "0");
    const day = String(date.getDate()).padStart(2, "0");
    const rating = ratingDisplay(log.rating, log.title?.type, tQuick);
    const note = log.note ? log.note : null;
    const profilePersonaKey = isPersonaKey(profile?.personaKey)
      ? profile.personaKey
      : null;
    const includeProfileSignature =
      profileComplete &&
      showProfileSignature &&
      Boolean(profile?.nickname?.trim() && profilePersonaKey);
    return {
      title: log.title.name,
      titleType: log.title?.type,
      format,
      note: showNote ? note : null,
      statusLabel: statusLabel(log.status, log.title?.type, tStatus),
      ratingLabel: showRatingLabel && rating ? rating.label : null,
      ratingValue: showRatingLabel && rating ? rating.value : null,
      date: `${year}.${month}.${day}`,
      posterUrl: log.seasonPosterUrl ?? log.title.posterUrl ?? null,
      showProfileSignature: includeProfileSignature,
      profileNickname: includeProfileSignature
        ? profile?.nickname?.trim()
        : null,
      profileAvatarUrl: includeProfileSignature
        ? avatarSrc(profilePersonaKey)
        : null,
      profilePersonaKey: includeProfileSignature ? profilePersonaKey : null,
      watermark: "ottline.app",
      theme: "default" as const,
    };
  }, [
    format,
    log,
    profile?.nickname,
    profile?.personaKey,
    profileComplete,
    showNote,
    showProfileSignature,
    showRatingLabel,
    tStatus,
    tQuick,
  ]);

  useEffect(() => {
    let active = true;
    async function buildPreview() {
      if (!open || !payload || ticketMode) return;
      try {
        const blob = await fetchShareCardBlob(payload);
        if (!active) return;
        const url = URL.createObjectURL(blob);
        setShareCardBlob(blob);
        setPreviewUrl((prev) => {
          if (prev) URL.revokeObjectURL(prev);
          return url;
        });
      } catch {
        // ignore preview failures
      }
    }
    buildPreview();
    return () => {
      active = false;
      setShareCardBlob(null);
      setPreviewUrl((prev) => {
        if (prev) URL.revokeObjectURL(prev);
        return null;
      });
    };
  }, [open, payload, ticketMode]);

  function filenameFor(log: WatchLog) {
    const safeTitle = log.title.name
      .replace(/[^a-zA-Z0-9가-힣_-]+/g, "_")
      .slice(0, 40);
    const suffix = format === "feed" ? "feed" : "story";
    return `ott-${safeTitle || "share"}-${suffix}.png`;
  }

  async function buildBlob() {
    if (shareCardBlob) return shareCardBlob;
    if (!payload) throw new Error("No share card payload");
    const blob = await fetchShareCardBlob(payload);
    setShareCardBlob(blob);
    return blob;
  }

  async function handleDownload() {
    if (!log) return;
    try {
      setBusy(true);
      const blob = await buildBlob();
      await downloadBlob(blob, filenameFor(log));
    } finally {
      setBusy(false);
    }
  }

  async function handleShare() {
    if (!log) return;
    try {
      setBusy(true);
      const blob = await buildBlob();
      const filename = filenameFor(log);
      const text = tShare("shareText", { title: log.title.name });
      const shared = await shareBlob(blob, filename, log.title.name, text);
      if (!shared) {
        await downloadBlob(blob, filename);
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <Sheet open={open} onOpenChange={(next) => (!next ? onClose() : null)}>
      <SheetContent
        side="bottom"
        className={cn(
          "max-h-[90dvh] overflow-y-auto rounded-t-lg border-t border-border bg-card text-card-foreground sm:mx-auto sm:max-w-5xl",
          "p-0",
        )}
      >
        <SheetHeader className="px-6 pt-6">
          <SheetTitle className="text-xl" ref={ticketHeading} tabIndex={-1}>
            {ticketMode && ticketEligible ? ticketCopy.pass : tShare("title")}
          </SheetTitle>
          {ticketMode && ticketEligible ? null : (
            <div className="text-xs text-muted-foreground">{tShare("description")}</div>
          )}
        </SheetHeader>

        {ticketMode && ticketEligible && log ? (
          <div className="mx-auto w-full max-w-lg space-y-4 px-6 pb-6">
            <button type="button" className={ticketStyles.textButton} onClick={() => {
              setTicketMode(false);
              ticketHeading.current?.focus();
            }}>{ticketCopy.image}</button>
            <TicketPublisher key={log.id} log={log} profile={profile} locale={locale} />
          </div>
        ) : (
        <div className="grid grid-cols-1 gap-6 px-6 pb-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,320px)]">
          <div className="space-y-4">
            <div className="rounded-lg border border-border bg-muted/60 p-4">
              <div className="mx-auto flex w-full justify-center">
                <div
                  className={cn(
                    "relative w-[280px] overflow-hidden rounded-lg bg-card shadow-sm",
                    previewAspect,
                  )}
                >
                  {previewUrl ? (
                    <img
                      src={previewUrl}
                      alt={tShare("previewAlt")}
                      className="h-full w-full object-cover"
                    />
                  ) : (
                    <output
                      className="flex h-full w-full flex-col justify-between bg-gradient-to-br from-background via-muted/70 to-card p-5 text-muted-foreground"
                      aria-live="polite"
                    >
                      <div className="flex items-start">
                        <div className="h-24 w-16 rounded-lg bg-background/70 shadow-sm motion-safe:animate-pulse" />
                      </div>
                      <div className="space-y-3">
                        <div className="space-y-2" aria-hidden="true">
                          <div className="h-4 w-3/4 rounded-full bg-background/80 motion-safe:animate-pulse" />
                          <div className="h-3 w-1/2 rounded-full bg-background/70 motion-safe:animate-pulse" />
                          <div className="h-3 w-5/6 rounded-full bg-background/60 motion-safe:animate-pulse" />
                        </div>
                        <div className="rounded-lg bg-background/85 px-4 py-3 shadow-sm">
                          <div className="flex items-center gap-2 text-xs font-semibold text-foreground">
                            <Loader2 className="h-3.5 w-3.5 motion-safe:animate-spin" />
                            <span>{tShare("previewGenerating")}</span>
                          </div>
                          <p className="mt-1 text-[11px] leading-relaxed text-muted-foreground">
                            {tShare("previewGeneratingDescription")}
                          </p>
                        </div>
                      </div>
                    </output>
                  )}
                </div>
              </div>
            </div>
            <div className="flex flex-wrap items-center gap-3">
              <label className="flex min-h-11 items-center gap-2 text-sm text-muted-foreground">
                <input
                  type="checkbox"
                  checked={showRatingLabel}
                  onChange={(e) => setShowRatingLabel(e.target.checked)}
                  className="h-4 w-4 rounded border-border"
                />
                {tShare("toggleRating")}
              </label>
              <label className="flex min-h-11 items-center gap-2 text-sm text-muted-foreground">
                <input
                  type="checkbox"
                  checked={showNote}
                  onChange={(e) => setShowNote(e.target.checked)}
                  className="h-4 w-4 rounded border-border"
                  disabled={!log?.note}
                />
                {tShare("toggleNote")}
              </label>
              {profileComplete ? (
                <label className="flex min-h-11 items-center gap-2 text-sm text-muted-foreground">
                  <input
                    type="checkbox"
                    checked={showProfileSignature}
                    onChange={(e) => setShowProfileSignature(e.target.checked)}
                    className="h-4 w-4 rounded border-border"
                  />
                  {tShare("toggleProfileSignature")}
                </label>
              ) : null}
            </div>
            <div className="flex flex-wrap items-center gap-3 text-xs text-muted-foreground">
              <span>{tShare("ratioLabel")}</span>
              <div className="flex items-center gap-2 rounded-lg border border-border bg-card p-1">
                <button
                  type="button"
                  onClick={() => setFormat("story")}
                  className={cn(
                    "min-h-11 rounded-lg px-4 py-2 text-sm font-medium transition",
                    format === "story"
                      ? "bg-secondary text-foreground ring-1 ring-border"
                      : "text-muted-foreground",
                  )}
                >
                  {tShare("ratioStory")}
                </button>
                <button
                  type="button"
                  onClick={() => setFormat("feed")}
                  className={cn(
                    "min-h-11 rounded-lg px-4 py-2 text-sm font-medium transition",
                    format === "feed"
                      ? "bg-secondary text-foreground ring-1 ring-border"
                      : "text-muted-foreground",
                  )}
                >
                  {tShare("ratioFeed")}
                </button>
              </div>
            </div>
          </div>

          <div className="space-y-3">
            {ticketEligible ? (
              <button type="button" className={`${ticketStyles.button} w-full`} onClick={() => setTicketMode(true)}>
                <Ticket aria-hidden="true" size={19} />{ticketCopy.pass}
              </button>
            ) : null}
            <button
              type="button"
              onClick={handleDownload}
              disabled={busy || !log}
              className="flex min-h-12 w-full items-center justify-center gap-2 rounded-lg border border-border bg-card px-4 py-3 text-base font-medium text-foreground hover:bg-muted disabled:opacity-50"
            >
              <Download className="h-4 w-4" />
              {tShare("downloadAction")}
            </button>
            <button
              type="button"
              onClick={handleShare}
              disabled={busy || !log || !shareCardBlob}
              className="flex min-h-12 w-full items-center justify-center gap-2 rounded-lg bg-primary px-4 py-3 text-base font-semibold text-primary-foreground hover:bg-primary/90 disabled:opacity-50"
            >
              {shareCardBlob ? (
                <Share2 className="h-4 w-4" />
              ) : (
                <Loader2 className="h-4 w-4 motion-safe:animate-spin" />
              )}
              {shareCardBlob ? tShare("shareAction") : tShare("preparing")}
            </button>
            <div className="text-[11px] text-muted-foreground">
              {tShare("sizeLabel", { size: sizeLabel })}
            </div>
          </div>
        </div>
        )}
      </SheetContent>
    </Sheet>
  );
}
