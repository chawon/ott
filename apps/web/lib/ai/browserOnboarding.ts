import { db } from "@/lib/db";
import { waitForLocalData } from "@/lib/localDataDeadline";
import {
  getDeviceId, getUserId, isDeviceDisconnectPending, setDeviceId, setPairingCode, setUserId,
} from "@/lib/localStore";

import { browserIdentity, type AuthorizationRequest, type BrowserSession } from "./approvalContract";

const confirmedBrowserKey = "watchlog.aiConfirmedBrowser.v1";

export function currentBrowserIdentity() {
  const userId = getUserId();
  const deviceId = getDeviceId();
  return userId && deviceId ? { userId, deviceId } : undefined;
}

export function rememberAiBrowser(identity: { userId: string; deviceId: string }) {
  localStorage.setItem(confirmedBrowserKey, JSON.stringify(identity));
}

export function lastApprovedAiBrowser() {
  const value = localStorage.getItem(confirmedBrowserKey);
  try {
    return value ? browserIdentity.safeParse(JSON.parse(value)).data : undefined;
  } catch {
    return undefined;
  }
}

function ensureUnlinkedBrowser() {
  if (getUserId() || getDeviceId() || isDeviceDisconnectPending() || localStorage.getItem("watchlog.lastSyncUserId")) {
    throw new Error("browser_changed");
  }
}

export async function localOnboardingSnapshot() {
  ensureUnlinkedBrowser();
  return waitForLocalData(db.transaction("r", [db.logs, db.titles, db.history, db.outbox, db.detachedRecords], async () => {
    const [logs, titles, history, outbox, detachedRecords] = await Promise.all([
      db.logs.toArray(), db.titles.toArray(), db.history.toArray(), db.outbox.toArray(), db.detachedRecords.count(),
    ]);
    ensureUnlinkedBrowser();
    if (
      detachedRecords > 0 ||
      logs.some((record) => record.syncStatus === "synced") ||
      outbox.some((item) => item.userId) ||
      (!logs.length && outbox.length)
    ) {
      throw new Error("browser_changed");
    }
    const savedTitles = new Map(titles.map((title) => [title.id, title]));
    const referenced = new Map(logs.map((log) => [log.titleId, log]));
    const titlesToSync = [...referenced].map(([id, log]) => {
      const title = savedTitles.get(id) ?? log.title;
      return {
        id, op: "upsert", updatedAt: title.updatedAt ?? log.updatedAt,
        payload: {
          type: title.type, name: title.name, year: title.year, genres: title.genres,
          overview: title.overview, posterUrl: title.posterUrl,
          author: title.author, publisher: title.publisher, isbn10: title.isbn10, isbn13: title.isbn13,
          pubdate: title.pubdate, provider: title.provider, providerId: title.providerId,
        },
      };
    });
    const ids = new Set(logs.map((log) => log.id));
    return {
      titles: titlesToSync,
      logs: logs.map((log) => ({
        id: log.id, updatedAt: log.updatedAt, createdAt: log.createdAt, deletedAt: log.deletedAt ?? null,
        payload: {
          titleId: log.titleId, status: log.status, rating: log.rating, note: log.note, ott: log.ott,
          seasonNumber: log.seasonNumber, episodeNumber: log.episodeNumber, seasonPosterUrl: log.seasonPosterUrl,
          seasonYear: log.seasonYear, origin: log.origin, spoiler: log.spoiler, watchedAt: log.watchedAt,
          place: log.place, occasion: log.occasion,
        },
      })),
      history: history.filter((entry) => ids.has(entry.logId)),
    };
  }));
}

async function fingerprint(value: unknown) {
  const bytes = new TextEncoder().encode(JSON.stringify(value));
  const hash = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes));
  return btoa(String.fromCharCode(...hash));
}

export async function onboardingKey(authorization: AuthorizationRequest, body: object) {
  const storageKey = "watchlog.aiOnboarding." + await fingerprint(authorization);
  const digest = await fingerprint(body);
  const saved = localStorage.getItem(storageKey);
  if (saved) {
    const [previousDigest, key] = saved.split(":");
    if (previousDigest !== digest) throw new Error("snapshot_changed");
    return key;
  }
  const key = btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(32))))
    .replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
  localStorage.setItem(storageKey, digest + ":" + key);
  return key;
}

export function installAiBrowserSession(session: BrowserSession) {
  ensureUnlinkedBrowser();
  setDeviceId(session.deviceId);
  setPairingCode(session.pairingCode);
  setUserId(session.userId);
  window.dispatchEvent(new Event("auth:changed"));
}
