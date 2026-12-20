"use client";

import { useLocale, useTranslations } from "next-intl";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import AndroidWatchReminderCard from "@/components/AndroidWatchReminderCard";
import ProfilePromptCard from "@/components/ProfilePromptCard";
import QuickLogDialog from "@/components/QuickLogDialog";
import ShareBottomSheet from "@/components/ShareBottomSheet";
import SoftwareApplicationJsonLd from "@/components/SoftwareApplicationJsonLd";
import EmptyHomeStories from "@/components/timeline-v2/EmptyHomeStories";
import HomeTimelineView from "@/components/timeline-v2/HomeTimelineView";
import WindowsQuickRecordBridge from "@/components/WindowsQuickRecordBridge";
import { closeFirstRecordComposer } from "@/lib/ai/firstRecordScope";
import { trackEvent } from "@/lib/analytics";
import { api, apiForDevice } from "@/lib/api";
import { buildDesktopQuickRecordUrl } from "@/lib/desktop-quick-record.mjs";
import {
  dismissProfilePrompt,
  getDeviceId,
  getDeviceIdentity,
  getUserId,
  isProfilePromptDismissed,
  isDeviceDisconnectPending,
  upsertLogsLocal,
} from "@/lib/localStore";
import { isProfileComplete } from "@/lib/profile";
import {
  extractShareIntentUrls,
  inferShareIntentPlatform,
  parseShareIntentText,
  sanitizeResolvedTitle,
} from "@/lib/shareIntent";
import { getInstallBannerMode } from "@/lib/store-acquisition.mjs";
import type {
  Status,
  TitleSearchItem,
  ActivationTitleSelection,
  ActivationSource,
  WatchLog,
} from "@/lib/types";
import { useHomeRecords } from "@/lib/useHomeRecords";
import { useUserProfile } from "@/lib/useUserProfile";

type ShareImportStatus = "imported" | "unresolved";
type ActivationContentType = "video" | "book";
const ACTIVATION_DISMISSED_KEY = "ottline.activation.dismissed";

function feedbackHref(source: string) {
  const params = new URLSearchParams({ source, from: "home" });
  return `/feedback?${params.toString()}`;
}

function platformFromCaptureKey(
  key: string | undefined,
  tQuick: ReturnType<typeof useTranslations>,
) {
  switch (key?.toLowerCase()) {
    case "netflix":
      return tQuick("platformNetflix");
    case "disney":
      return tQuick("platformDisney");
    case "tving":
      return tQuick("platformTving");
    case "wavve":
      return tQuick("platformWavve");
    case "coupang":
      return tQuick("platformCoupang");
    case "watcha":
      return tQuick("platformWatcha");
    default:
      return undefined;
  }
}

export default function HomePage() {
  const locale = useLocale();
  const router = useRouter();
  const tMetadata = useTranslations("Metadata");
  const tQuick = useTranslations("QuickLogCard");
  const [composerOpen, setComposerOpen] = useState(false);
  const [quickType, setQuickType] = useState<"video" | "book">("video");
  const [shareOpen, setShareOpen] = useState(false);
  const savedInComposer = useRef(false);
  const [shareLog, setShareLog] = useState<WatchLog | null>(null);
  const [sharedQuery, setSharedQuery] = useState<string>("");
  const [sharedContentType, setSharedContentType] = useState<"video" | "book">(
    "video",
  );
  const [sharedPlatform, setSharedPlatform] = useState<string>("");
  const [windowsQuickRecordHref, setWindowsQuickRecordHref] = useState<
    string | null
  >(null);
  const [shareImportStatus, setShareImportStatus] =
    useState<ShareImportStatus | null>(null);
  const [autoFocusSearch, setAutoFocusSearch] = useState(false);
  const [hasAccount, setHasAccount] = useState(false);
  const [profilePromptHidden, setProfilePromptHidden] = useState(true);
  const [activationContentType, setActivationContentType] =
    useState<ActivationContentType>("video");
  const [activationDismissed, setActivationDismissed] = useState<
    boolean | null
  >(null);
  const [activationForcedBypass, setActivationForcedBypass] = useState(false);
  const [activationTitleSelection, setActivationTitleSelection] =
    useState<ActivationTitleSelection | null>(null);
  const [highlightedStatus, setHighlightedStatus] = useState<Status | null>(
    null,
  );
  const [searchFocusSignal, setSearchFocusSignal] = useState(0);
  const { profile } = useUserProfile();
  const {
    state: recordState,
    logs,
    paired,
    loadFailed,
    retryRead,
  } = useHomeRecords();

  const refreshProfilePromptState = useCallback(() => {
    setHasAccount(
      Boolean(getUserId() && getDeviceId() && !isDeviceDisconnectPending()),
    );
    setProfilePromptHidden(isProfilePromptDismissed());
  }, []);

  const focusQuickLog = useCallback(() => {
    setComposerOpen(true);
    setAutoFocusSearch(true);
  }, []);

  useEffect(() => {
    const openComposer = () => {
      setComposerOpen(true);
      setAutoFocusSearch(true);
      setSearchFocusSignal((value) => value + 1);
    };
    window.addEventListener("ottline:quick-log", openComposer);
    return () => window.removeEventListener("ottline:quick-log", openComposer);
  }, []);

  const handleComposerOpenChange = useCallback((open: boolean) => {
    setComposerOpen(open);
    if (!open) {
      const returnToFirstRecord = closeFirstRecordComposer(savedInComposer.current);
      savedInComposer.current = false;
      if (returnToFirstRecord) router.replace(returnToFirstRecord);
      setSharedQuery("");
      setSharedPlatform("");
      setWindowsQuickRecordHref(null);
      setShareImportStatus(null);
      setActivationTitleSelection(null);
      setHighlightedStatus(null);
    }
  }, [router]);

  const hideActivationCurrent = useCallback(() => {
    setActivationDismissed(true);
  }, []);

  const dismissActivationForSession = useCallback(() => {
    if (typeof window !== "undefined") {
      window.sessionStorage.setItem(ACTIVATION_DISMISSED_KEY, "1");
    }
    setActivationDismissed(true);
    void trackEvent("activation_dismiss", {
      contentType: activationContentType,
    });
  }, [activationContentType]);

  useEffect(() => {
    if (typeof window === "undefined") return;
    setActivationDismissed(
      window.sessionStorage.getItem(ACTIVATION_DISMISSED_KEY) === "1",
    );
  }, []);

  useEffect(() => {
    if (typeof window === "undefined") return;
    let cancelled = false;
    refreshProfilePromptState();

    (async () => {
      const params = new URLSearchParams(window.location.search);
      const quickEnabled = params.get("quick") === "1";
      const quickTypeParam = params.get("quick_type");
      const quickFocus = params.get("quick_focus") === "1";
      const captureTitle = params.get("capture_title")?.trim();
      const captureType = params.get("capture_type");
      const capturePlatform =
        platformFromCaptureKey(
          params.get("capture_platform_key")?.trim(),
          tQuick,
        ) ?? params.get("capture_platform")?.trim();
      const fromWatchReminder =
        params.get("source") === "android-watch-reminder";
      const rawShared = [params.get("shared_text"), params.get("shared_url")]
        .filter((v): v is string => Boolean(v?.trim()))
        .join("\n");
      const rawSubject = params.get("shared_subject");
      const hasSharedInput = Boolean(rawShared.trim() || rawSubject?.trim());

      if (!cancelled) {
        const shouldOpenComposer =
          quickEnabled ||
          quickFocus ||
          Boolean(captureTitle) ||
          Boolean(captureType) ||
          Boolean(capturePlatform) ||
          fromWatchReminder ||
          hasSharedInput;
        setActivationForcedBypass(shouldOpenComposer);
        if (shouldOpenComposer) setComposerOpen(true);
      }

      if (quickEnabled) {
        if (!cancelled) {
          if (quickTypeParam === "book" || quickTypeParam === "video") {
            setQuickType(quickTypeParam);
          }
          if (quickFocus) {
            setAutoFocusSearch(true);
          }
        }
      }

      if (!cancelled) {
        if (captureType === "book" || captureType === "video") {
          setSharedContentType(captureType);
          setQuickType(captureType);
        }
        if (capturePlatform) {
          setSharedPlatform(capturePlatform);
        }
        if (fromWatchReminder) {
          setAutoFocusSearch(true);
        }
      }

      if (captureTitle && !cancelled) {
        setSharedQuery(captureTitle);
        setShareImportStatus("imported");
        setAutoFocusSearch(true);
        if (
          quickEnabled &&
          !hasSharedInput &&
          !fromWatchReminder &&
          params.get("native_handoff") !== "1" &&
          getInstallBannerMode({
            userAgent: navigator.userAgent,
            maxTouchPoints: navigator.maxTouchPoints,
            displayMode: window.matchMedia("(display-mode: standalone)").matches
              ? "standalone"
              : "browser",
            embedded: window.self !== window.top,
          }) === "windows-store"
        ) {
          setWindowsQuickRecordHref(
            buildDesktopQuickRecordUrl({
              title: captureTitle,
              platform: capturePlatform,
              type: captureType,
            }),
          );
        }
      }

      const platform = inferShareIntentPlatform(rawShared, rawSubject);
      if (platform && !cancelled) setSharedPlatform(platform);
      const parsed = parseShareIntentText(rawShared, rawSubject);
      if (parsed) {
        if (!cancelled) {
          setSharedQuery(parsed.query);
          setSharedContentType(parsed.contentType);
          setShareImportStatus("imported");
        }
        return;
      }

      const firstUrl = extractShareIntentUrls(rawShared, rawSubject)[0];
      if (!firstUrl) {
        if (hasSharedInput && !cancelled) {
          setShareImportStatus("unresolved");
          setAutoFocusSearch(true);
        }
        return;
      }
      try {
        const r = await fetch(
          `/share-resolve?url=${encodeURIComponent(firstUrl)}`,
          {
            method: "GET",
            cache: "no-store",
          },
        );
        if (!r.ok) return;
        const data = (await r.json()) as { title?: string | null };
        const title = sanitizeResolvedTitle(data.title);
        if (!title) {
          if (!cancelled) {
            setShareImportStatus("unresolved");
            setAutoFocusSearch(true);
          }
          return;
        }
        if (cancelled) return;
        setSharedQuery(title.slice(0, 160));
        setSharedContentType("video");
        setShareImportStatus("imported");
      } catch {
        if (!cancelled) {
          setShareImportStatus("unresolved");
          setAutoFocusSearch(true);
        }
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [refreshProfilePromptState, tQuick]);

  const handleActivationSelect = useCallback(
    (item: TitleSearchItem, source: ActivationSource) => {
      setQuickType(item.type === "book" ? "book" : "video");
      setHighlightedStatus(null);
      setSharedQuery("");
      setSharedPlatform("");
      setShareImportStatus(null);
      if (item.type !== "book") hideActivationCurrent();
      setActivationTitleSelection({ item, source });
      focusQuickLog();
    },
    [focusQuickLog, hideActivationCurrent],
  );

  const handleActivationBookStatusSelect = useCallback(
    (status: Status) => {
      setActivationContentType("book");
      setQuickType("book");
      setHighlightedStatus(status);
      setSharedQuery("");
      setSharedPlatform("");
      setShareImportStatus(null);
      void trackEvent("activation_search_open", {
        contentType: "book",
        source: "search_result",
      });
      setAutoFocusSearch(true);
      setSearchFocusSignal((value) => value + 1);
      focusQuickLog();
    },
    [focusQuickLog],
  );

  const handleActivationFindOther = useCallback(
    (type: ActivationContentType) => {
      setActivationContentType(type);
      setQuickType(type);
      setHighlightedStatus(null);
      setSharedQuery("");
      setSharedPlatform("");
      setShareImportStatus(null);
      if (type === "book") {
        void trackEvent("activation_search_open", {
          contentType: type,
          source: "search_result",
        });
      } else {
        hideActivationCurrent();
      }
      setAutoFocusSearch(true);
      setSearchFocusSignal((value) => value + 1);
      focusQuickLog();
    },
    [focusQuickLog, hideActivationCurrent],
  );

  const handleQuickTypeChange = useCallback((type: "video" | "book") => {
    setQuickType(type);
    if (type === "video") setHighlightedStatus(null);
  }, []);

  useEffect(() => {
    const device = getDeviceIdentity();
    if (!device || isDeviceDisconnectPending()) return;
    const controller = new AbortController();
    void apiForDevice<WatchLog[]>("/logs?limit=8", device, {
      signal: controller.signal,
    })
      .then((recent) => {
        if (!controller.signal.aborted)
          return upsertLogsLocal(recent, device.userId, device.deviceId);
      })
      .catch(() => {
        // The local timeline remains available when the recent request fails.
      });
    return () => controller.abort();
  }, []);

  useEffect(() => {
    window.addEventListener("sync:updated", refreshProfilePromptState);
    window.addEventListener("auth:changed", refreshProfilePromptState);
    window.addEventListener("auth:revoked", refreshProfilePromptState);
    return () => {
      window.removeEventListener("sync:updated", refreshProfilePromptState);
      window.removeEventListener("auth:changed", refreshProfilePromptState);
      window.removeEventListener("auth:revoked", refreshProfilePromptState);
    };
  }, [refreshProfilePromptState]);

  const showProfilePrompt =
    logs.length > 0 &&
    hasAccount &&
    !profilePromptHidden &&
    !isProfileComplete(profile);
  return (
    <>
      <SoftwareApplicationJsonLd
        locale={locale}
        description={tMetadata("description")}
      />
      <HomeTimelineView
        logs={logs}
        loading={recordState === "loading"}
        loadFailed={loadFailed}
        onRetryRead={retryRead}
        onRecord={focusQuickLog}
        onShare={(log) => {
          setShareLog(log);
          setShareOpen(true);
        }}
      />
      {recordState === "empty" && activationDismissed !== null && (
        <EmptyHomeStories
          activation={
            paired || activationDismissed || activationForcedBypass
              ? null
              : {
                  contentType: activationContentType,
                  onContentTypeChange: setActivationContentType,
                  onDismiss: dismissActivationForSession,
                  onSelect: handleActivationSelect,
                  onBookStatusSelect: handleActivationBookStatusSelect,
                  onFindOther: handleActivationFindOther,
                }
          }
        />
      )}
      <QuickLogDialog
        open={composerOpen}
        onOpenChange={handleComposerOpenChange}
        onCreated={(created, options) => {
          savedInComposer.current = true;
          if (options?.shareCard) {
            setShareLog(created);
            setShareOpen(true);
          }
        }}
        onContentTypeChange={handleQuickTypeChange}
        initialContentType={sharedQuery ? sharedContentType : quickType}
        initialSearchQuery={sharedQuery}
        initialPlatform={sharedPlatform}
        autoFocusSearch={autoFocusSearch}
        searchFocusSignal={searchFocusSignal}
        searchAccessory={
          windowsQuickRecordHref ? (
            <WindowsQuickRecordBridge href={windowsQuickRecordHref} />
          ) : null
        }
        shareImportStatus={windowsQuickRecordHref ? null : shareImportStatus}
        shareImportFeedbackHref={feedbackHref("android-alpha-share")}
        activationTitleSelection={activationTitleSelection}
        highlightedStatus={highlightedStatus}
      />
      {logs.length > 0 ? (
        <div className="mt-8">
          <AndroidWatchReminderCard />
        </div>
      ) : null}
      {showProfilePrompt ? (
        <div className="mt-8">
          <ProfilePromptCard
            onDismiss={() => {
              dismissProfilePrompt();
              refreshProfilePromptState();
            }}
          />
        </div>
      ) : null}
      <ShareBottomSheet
        open={shareOpen}
        log={shareLog}
        onClose={() => setShareOpen(false)}
      />
    </>
  );
}
