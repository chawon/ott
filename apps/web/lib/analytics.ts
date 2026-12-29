"use client";

import {
  type AndroidAppContext,
  type GooglePlayTwaSignal,
  getGooglePlayTwaSignal,
  readAndroidAppContext,
  readAndroidAppContextFromCurrentUrl,
} from "@/lib/androidAppContext";
import { ensureAnalyticsClientId, getUserId } from "@/lib/localStore";
import { safeUUID } from "@/lib/utils";
import {
  normalizeOwnedEntrySource,
  normalizePublicPageViewPath,
  pageOpenEventForPath,
  parsePendingAppOpen,
  shouldTrackAppOpenForSession,
} from "./analytics-session.mjs";
import { appleDevice } from "./store-acquisition.mjs";
import { normalizeStoryTicketPath, storyTicketLocale } from "./story-ticket/path.mjs";
import type { TicketLocale } from "./story-ticket/model";
import type { FeedbackDiagnostics, Status, TitleType } from "./types";

export {
  normalizeOwnedEntrySource,
  normalizePublicPageViewPath,
  pageOpenEventForPath,
  parsePendingAppOpen,
  shouldTrackAppOpenForSession,
} from "./analytics-session.mjs";

export type AnalyticsPlatform = "web" | "pwa" | "twa";
type DeviceType = "mobile" | "tablet" | "desktop";
type OsFamily =
  | "ios"
  | "android"
  | "windows"
  | "macos"
  | "linux"
  | "chromeos"
  | "unknown";
type BrowserFamily =
  | "chrome"
  | "safari"
  | "edge"
  | "firefox"
  | "samsung_internet"
  | "in_app"
  | "unknown";
type InstallState = "browser" | "pwa_installed" | "twa";
type RuntimeContext = {
  platform: AnalyticsPlatform;
  androidAppContext: AndroidAppContext | null;
  androidTwaSignal?: GooglePlayTwaSignal;
};
type UtmProperties = Partial<{
  utmSource: string;
  utmMedium: string;
  utmCampaign: string;
  utmTerm: string;
  utmContent: string;
}>;

const ANALYTICS_SESSION_ID_KEY = "watchlog.analytics.sessionId";
const APP_OPEN_SENT_SESSION_KEY = "watchlog.analytics.appOpenSentSessionId";
const APP_OPEN_PENDING_KEY = "watchlog.analytics.appOpenPending";
const PUBLIC_PAGE_VIEW_SENT_PREFIX =
  "watchlog.analytics.publicPageViewSentSessionId";
const PUBLIC_PAGE_VIEW_PENDING_PREFIX =
  "watchlog.analytics.publicPageViewPending";
type PendingAppOpen = {
  sessionId: string;
  eventId: string;
  occurredAt: string;
};

function detectRuntimeContext(): RuntimeContext {
  if (typeof window === "undefined") {
    return { platform: "web", androidAppContext: null };
  }
  const currentAndroidAppContext = readAndroidAppContextFromCurrentUrl();
  const storedAndroidAppContext = readAndroidAppContext();
  const androidAppContext = currentAndroidAppContext ?? storedAndroidAppContext;
  const isStandalone = window.matchMedia?.(
    "(display-mode: standalone)",
  ).matches;
  const androidTwaSignal = getGooglePlayTwaSignal() ?? undefined;

  if (androidTwaSignal) {
    return {
      platform: "twa",
      androidAppContext,
      androidTwaSignal,
    };
  }

  if (isStandalone) {
    return { platform: "pwa", androidAppContext };
  }

  return { platform: "web", androidAppContext };
}

function detectDeviceType(): DeviceType {
  if (typeof window === "undefined") return "desktop";
  const ua = window.navigator.userAgent.toLowerCase();
  const touchPoints = window.navigator.maxTouchPoints ?? 0;
  const isTablet =
    /ipad|tablet|playbook|silk/i.test(ua) ||
    (ua.includes("android") && !ua.includes("mobile")) ||
    (ua.includes("macintosh") && touchPoints > 1);
  if (isTablet) return "tablet";
  if (/mobi|iphone|ipod|android/i.test(ua)) return "mobile";
  return "desktop";
}

function detectOsFamily(): OsFamily {
  if (typeof window === "undefined") return "unknown";
  const ua = window.navigator.userAgent.toLowerCase();
  const apple = appleDevice({
    userAgent: ua,
    maxTouchPoints: window.navigator.maxTouchPoints,
  });
  if (apple === "iphone" || apple === "ipad" || /iphone|ipad|ipod|ios/.test(ua))
    return "ios";
  if (ua.includes("android")) return "android";
  if (ua.includes("windows")) return "windows";
  if (ua.includes("mac os x") || ua.includes("macintosh")) return "macos";
  if (ua.includes("cros")) return "chromeos";
  if (ua.includes("linux")) return "linux";
  return "unknown";
}

export function feedbackDiagnostics(locale: string): FeedbackDiagnostics {
  const { platform, androidAppContext } = detectRuntimeContext();
  const osFamily = detectOsFamily();
  return {
    clientPlatform: platform,
    appVersion: platform === "twa" ? androidAppContext?.versionName : "web",
    osFamily: osFamily === "unknown" ? undefined : osFamily,
    locale,
  };
}

function detectBrowserFamily(): BrowserFamily {
  if (typeof window === "undefined") return "unknown";
  const ua = window.navigator.userAgent.toLowerCase();
  if (ua.includes("wv") || ua.includes("; wv")) return "in_app";
  if (ua.includes("samsungbrowser")) return "samsung_internet";
  if (ua.includes("edg/")) return "edge";
  if (ua.includes("firefox") || ua.includes("fxios")) return "firefox";
  if (ua.includes("crios") || ua.includes("chrome")) return "chrome";
  if (ua.includes("safari")) return "safari";
  return "unknown";
}

function detectInstallState(platform: AnalyticsPlatform): InstallState {
  if (platform === "twa") return "twa";
  if (platform === "pwa") return "pwa_installed";
  return "browser";
}

function sessionValue(key: string, fallback: () => string) {
  if (typeof sessionStorage === "undefined") return fallback();
  const existing = sessionStorage.getItem(key);
  if (existing) return existing;
  const next = fallback();
  sessionStorage.setItem(key, next);
  return next;
}

function getCurrentPathname() {
  if (typeof window === "undefined") return "unknown";
  return normalizeStoryTicketPath(window.location.pathname || "/");
}

function getLandingPath() {
  return normalizeStoryTicketPath(
    sessionValue("watchlog.analytics.landingPath", getCurrentPathname),
  );
}

function getCurrentReferrerOrigin() {
  if (typeof document === "undefined") return "unknown";
  if (!document.referrer) return "direct";
  try {
    return new URL(document.referrer).origin;
  } catch {
    return "unknown";
  }
}

function getReferrerOrigin() {
  return sessionValue("watchlog.analytics.referrer", getCurrentReferrerOrigin);
}

function getCurrentUtmProperties(): UtmProperties {
  if (typeof window === "undefined") return {};

  const params = new URLSearchParams(window.location.search);
  const next: UtmProperties = {};
  const mappings = [
    ["utm_source", "utmSource"],
    ["utm_medium", "utmMedium"],
    ["utm_campaign", "utmCampaign"],
    ["utm_term", "utmTerm"],
    ["utm_content", "utmContent"],
  ] as const;
  for (const [param, prop] of mappings) {
    const value = params.get(param)?.trim();
    if (value) next[prop] = value.slice(0, 128);
  }
  return next;
}

function getUtmProperties(): UtmProperties {
  if (typeof window === "undefined" || typeof sessionStorage === "undefined") {
    return {};
  }
  const key = "watchlog.analytics.utm";
  const existing = sessionStorage.getItem(key);
  if (existing) {
    try {
      return JSON.parse(existing) as UtmProperties;
    } catch {
      return {};
    }
  }
  const next = getCurrentUtmProperties();
  sessionStorage.setItem(key, JSON.stringify(next));
  return next;
}

function getCurrentEntrySource() {
  if (typeof window === "undefined") return undefined;
  return (
    normalizeOwnedEntrySource(
      new URLSearchParams(window.location.search).get("source"),
    ) ?? undefined
  );
}

function getEntrySource() {
  if (typeof window === "undefined" || typeof sessionStorage === "undefined") {
    return undefined;
  }
  const key = "watchlog.analytics.entrySource";
  const existing = sessionStorage.getItem(key);
  if (existing !== null) {
    return normalizeOwnedEntrySource(existing) ?? undefined;
  }

  const source = getCurrentEntrySource();
  sessionStorage.setItem(key, source ?? "");
  return source ?? undefined;
}

function buildAndroidAppProperties(context: RuntimeContext) {
  const androidAppContext = context.androidAppContext;
  if (!context.androidTwaSignal) return {};

  return {
    ...(androidAppContext?.versionName
      ? { androidAppVersion: androidAppContext.versionName }
      : {}),
    ...(androidAppContext?.versionCode
      ? { androidAppVersionCode: androidAppContext.versionCode }
      : {}),
    ...(context.androidTwaSignal
      ? { androidTwaSignal: context.androidTwaSignal }
      : {}),
  };
}

function buildContextProperties(
  context: RuntimeContext,
  contextScope: "session" | "page" = "session",
) {
  const platform = context.platform;
  const isPageContext = contextScope === "page";
  const entrySource = isPageContext
    ? getCurrentEntrySource()
    : getEntrySource();
  return {
    hostname:
      typeof window !== "undefined" ? window.location.hostname : "unknown",
    landingPath: isPageContext ? getCurrentPathname() : getLandingPath(),
    referrer: isPageContext ? getCurrentReferrerOrigin() : getReferrerOrigin(),
    locale:
      typeof document !== "undefined"
        ? document.documentElement.lang || "unknown"
        : "unknown",
    browserLocale:
      typeof navigator !== "undefined" ? navigator.language : "unknown",
    deviceType: detectDeviceType(),
    osFamily: detectOsFamily(),
    browserFamily: detectBrowserFamily(),
    installState: detectInstallState(platform),
    ...(entrySource ? { entrySource } : {}),
    ...buildAndroidAppProperties(context),
    ...(isPageContext ? getCurrentUtmProperties() : getUtmProperties()),
  };
}

export function ensureSessionId(): string {
  if (typeof sessionStorage === "undefined") return `no-session-${safeUUID()}`;
  const existing = sessionStorage.getItem(ANALYTICS_SESSION_ID_KEY);
  if (existing) return existing;
  const created = safeUUID();
  sessionStorage.setItem(ANALYTICS_SESSION_ID_KEY, created);
  return created;
}

export type TicketViewerRole = "sender_self" | "recipient";
export type CalendarEventName =
  | "calendar_entry_impression"
  | "calendar_open"
  | "calendar_month_change"
  | "calendar_day_select"
  | "recall_eligibility"
  | "recall_impression"
  | "recall_detail_open";
type TicketEvent = { titleType: TitleType; viewerRole: TicketViewerRole } & (
  | { name: "story_ticket_share_sheet_open" | "story_ticket_issue" | "story_ticket_share" | "story_ticket_copy" | "story_ticket_open" }
  | { name: "story_ticket_watch_click"; actionType: "direct_detail" | "platform_search" | "info_fallback" }
  | { name: "story_ticket_draft_open"; status: "WISHLIST" | "DONE" }
  | { name: "log_create" | "first_log_create"; status: Status; isFirstLog: boolean }
);

export async function trackStoryTicketEvent(locale: TicketLocale, event: TicketEvent) {
  try {
    const properties: Record<string, string | boolean> = {
      landingPath: locale === "en" ? "/en/t/[ticket]" : "/t/[ticket]",
      viewerRole: event.viewerRole,
      titleType: event.titleType,
    };
    if (event.name === "story_ticket_watch_click") properties.actionType = event.actionType;
    if (event.name === "story_ticket_draft_open") properties.status = event.status;
    if (event.name === "log_create" || event.name === "first_log_create") {
      properties.entryPoint = "story_ticket";
      properties.status = event.status;
      properties.isFirstLog = event.isFirstLog;
    }
    const response = await fetch("/api/nalytic/events", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      cache: "no-store",
      credentials: "omit",
      referrerPolicy: "no-referrer",
      keepalive: true,
      body: JSON.stringify({
        eventId: safeUUID(),
        eventName: event.name,
        platform: detectRuntimeContext().platform,
        sessionId: ensureSessionId(),
        clientVersion: "web",
        occurredAt: new Date().toISOString(),
        properties,
      }),
    });
    return response.ok;
  } catch {
    return false;
  }
}

export async function trackEvent(
  eventName:
    | "app_open"
    | "public_page_view"
    | "login_success"
    | "log_create"
    | "first_log_create"
    | "activation_impression"
    | "activation_dismiss"
    | "activation_content_type_select"
    | "activation_status_select"
    | "activation_search_open"
    | "title_search"
    | "title_select"
    | "together_open"
    | "home_wishlist_click"
    | "recommendation_open"
    | "recommendation_refresh"
    | "recommendation_dismiss"
    | "h1_recap_impression"
    | "h1_recap_share"
    | "h1_recap_notice_impression"
    | "h1_recap_notice_click"
    | "h1_recap_notice_dismiss"
    | "year_end_recap_impression"
    | "year_end_recap_notice_impression"
    | "year_end_recap_notice_click"
    | "year_end_recap_notice_dismiss"
    | "year_end_recap_first_record"
    | "year_end_recap_card_generate"
    | "year_end_recap_card_download"
    | "year_end_recap_card_web_share"
    | "bookshelf_open"
    | "bookshelf_category_open"
    | "guide_cta_click"
    | "ai_prompt_copy"
    | "android_play_cta_impression"
    | "android_play_cta_click"
    | "android_play_cta_dismiss"
    | "ios_appstore_cta_impression"
    | "ios_appstore_cta_click"
    | "ios_appstore_cta_dismiss"
    | "macos_appstore_cta_impression"
    | "macos_appstore_cta_click"
    | "macos_appstore_cta_dismiss"
    | "windows_store_cta_impression"
    | "windows_store_cta_click"
    | "windows_store_cta_dismiss"
    | "android_reminder_card_impression"
    | "android_reminder_card_open"
    | "android_reminder_card_dismiss"
    | CalendarEventName,
  properties?: Record<string, unknown>,
  options?: {
    eventId?: string;
    occurredAt?: string;
    sessionId?: string;
    contextScope?: "session" | "page";
  },
) {
  try {
    // A bearer-link page only emits the explicitly shaped events above.
    if (storyTicketLocale(getCurrentPathname())) return false;
    const runtimeContext = detectRuntimeContext();
    const platform = runtimeContext.platform;
    const promptCopy = eventName === "ai_prompt_copy";
    const homeNavigation = eventName === "together_open" || eventName === "home_wishlist_click";
    const calendar = eventName.startsWith("calendar_") || eventName.startsWith("recall_");
    const userId = promptCopy ? null : getUserId();
    const clientId = promptCopy ? null : ensureAnalyticsClientId();

    const res = await fetch("/api/nalytic/events", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(userId ? { "X-User-Id": userId } : {}),
        ...(clientId ? { "X-Client-Id": clientId } : {}),
      },
      cache: "no-store",
      ...(calendar ? { keepalive: true } : {}),
      body: JSON.stringify({
        eventId: options?.eventId ?? safeUUID(),
        eventName,
        platform,
        sessionId: options?.sessionId ?? ensureSessionId(),
        clientVersion: "web",
        occurredAt: options?.occurredAt ?? new Date().toISOString(),
        properties: promptCopy
          ? { success: properties?.success === true, includeContext: properties?.includeContext === true }
          : calendar ? properties ?? {} : homeNavigation ? properties : {
              ...buildContextProperties(runtimeContext, options?.contextScope),
              ...(properties ?? {}),
            },
      }),
    });

    if (!res.ok) {
      throw new Error(`Analytics ${res.status}`);
    }
    return true;
  } catch {
    // analytics should not break UX
    return false;
  }
}

export async function trackAppOpenOnce() {
  try {
    if (typeof sessionStorage === "undefined") return;

    const sessionId = ensureSessionId();
    const trackedSessionId = sessionStorage.getItem(APP_OPEN_SENT_SESSION_KEY);
    if (!shouldTrackAppOpenForSession(trackedSessionId, sessionId)) return;

    let pending: PendingAppOpen | null = parsePendingAppOpen(
      sessionStorage.getItem(APP_OPEN_PENDING_KEY),
      sessionId,
    );

    if (!pending) {
      pending = {
        sessionId,
        eventId: safeUUID(),
        occurredAt: new Date().toISOString(),
      };
      sessionStorage.setItem(APP_OPEN_PENDING_KEY, JSON.stringify(pending));
    }

    const sent = await trackEvent("app_open", undefined, pending);
    if (sent) {
      sessionStorage.setItem(APP_OPEN_SENT_SESSION_KEY, sessionId);
      sessionStorage.removeItem(APP_OPEN_PENDING_KEY);
    }
  } catch {
    // Analytics should not break UX when session storage is unavailable.
  }
}

async function trackPublicPageViewOnce(pathname: string) {
  try {
    if (typeof sessionStorage === "undefined") return;

    const publicPath = normalizePublicPageViewPath(pathname);
    if (!publicPath) return;

    const sessionId = ensureSessionId();
    const keySuffix = encodeURIComponent(publicPath);
    const sentKey = `${PUBLIC_PAGE_VIEW_SENT_PREFIX}:${keySuffix}`;
    const pendingKey = `${PUBLIC_PAGE_VIEW_PENDING_PREFIX}:${keySuffix}`;
    const trackedSessionId = sessionStorage.getItem(sentKey);
    if (!shouldTrackAppOpenForSession(trackedSessionId, sessionId)) return;

    let pending: PendingAppOpen | null = parsePendingAppOpen(
      sessionStorage.getItem(pendingKey),
      sessionId,
    );

    if (!pending) {
      pending = {
        sessionId,
        eventId: safeUUID(),
        occurredAt: new Date().toISOString(),
      };
      sessionStorage.setItem(pendingKey, JSON.stringify(pending));
    }

    const sent = await trackEvent(
      "public_page_view",
      { pagePath: publicPath },
      { ...pending, contextScope: "page" },
    );
    if (sent) {
      sessionStorage.setItem(sentKey, sessionId);
      sessionStorage.removeItem(pendingKey);
    }
  } catch {
    // Analytics should not break UX when session storage is unavailable.
  }
}

export async function trackPageOpenOnce(pathname: string) {
  if (pageOpenEventForPath(pathname) === "public_page_view") {
    await trackPublicPageViewOnce(pathname);
    return;
  }
  await trackAppOpenOnce();
}
