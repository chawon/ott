import { normalizeBookIsbn13 } from "./bookshelf";
import { db, type LocalWatchLog, type OutboxItem } from "./db";
import type { Title, UserProfile, WatchLog, WatchLogHistory } from "./types";
import { type FeelingScore, safeUUID } from "./utils";

const PROFILE_CACHE_KEY = "watchlog.profile.v1";
const PROFILE_PROMPT_DISMISSED_KEY = "watchlog.profilePromptDismissed";
export const LOG_CACHE_CHECKPOINT_KEY = "watchlog.logCacheCheckpoint.v1";
const DISCONNECTED_DEVICE_KEY = "watchlog.deviceDisconnectPending.v1";

export type DeviceIdentity = { userId: string; deviceId: string };
let disconnecting: { device: DeviceIdentity; work: Promise<boolean> } | null =
  null;

export function getDeviceIdentity(): DeviceIdentity | null {
  const userId = getUserId();
  const deviceId = getDeviceId();
  return userId && deviceId ? { userId, deviceId } : null;
}

export function isCurrentDevice(device: DeviceIdentity) {
  return getUserId() === device.userId && getDeviceId() === device.deviceId;
}

export function isDeviceDisconnectPending() {
  const deviceId = getDeviceId();
  return (
    !!deviceId &&
    (disconnecting?.device.deviceId === deviceId ||
      localStorage.getItem(DISCONNECTED_DEVICE_KEY) === deviceId)
  );
}

export function subscribeToDeviceChanges(listener: () => void) {
  const events = ["auth:changed", "auth:revoked"];
  function onStorage(event: StorageEvent) {
    if (
      event.key === null ||
      [
        "watchlog.userId",
        "watchlog.deviceId",
        DISCONNECTED_DEVICE_KEY,
      ].includes(event.key)
    )
      listener();
  }
  for (const event of events) window.addEventListener(event, listener);
  window.addEventListener("storage", onStorage);
  return () => {
    for (const event of events) window.removeEventListener(event, listener);
    window.removeEventListener("storage", onStorage);
  };
}

function nowIso() {
  return new Date().toISOString();
}

export async function upsertTitleLocal(title: Title) {
  await db.titles.put({
    ...title,
    updatedAt: title.updatedAt ?? nowIso(),
  });
}

export async function upsertLogLocal(log: WatchLog) {
  await upsertTitleLocal(log.title);
  const existing = await db.logs.get(log.id);
  if (existing) {
    if (existing.deletedAt && !log.deletedAt) return;
    if (
      existing.updatedAt &&
      log.updatedAt &&
      new Date(existing.updatedAt) > new Date(log.updatedAt)
    )
      return;
  }
  const local: LocalWatchLog = {
    ...log,
    titleId: log.title.id,
    updatedAt: log.updatedAt ?? nowIso(),
  };
  await db.logs.put(local);
}

function requireLogCacheOwner(userId: string | null, deviceId: string | null) {
  if (
    userId !== getUserId() ||
    deviceId !== getDeviceId() ||
    isDeviceDisconnectPending()
  )
    throw new Error("The active account changed during the log request");
}

export async function upsertLogsLocal(
  logs: WatchLog[],
  userId = getUserId(),
  deviceId = getDeviceId(),
) {
  requireLogCacheOwner(userId, deviceId);
  if (logs.length === 0) return;
  await db.transaction("rw", db.logs, db.titles, db.outbox, async () => {
    requireLogCacheOwner(userId, deviceId);
    const pending = new Set((await listCurrentOutbox()).map(outboxLogId));
    await db.titles.bulkPut(
      logs.map((l) => ({
        ...l.title,
        updatedAt: l.title.updatedAt ?? nowIso(),
      })),
    );
    const existingLogs = await db.logs.bulkGet(logs.map((l) => l.id));
    const existingMap = new Map(
      existingLogs.filter((l): l is LocalWatchLog => !!l).map((l) => [l.id, l]),
    );

    const toPut: LocalWatchLog[] = [];
    for (const log of logs) {
      if (pending.has(log.id)) continue;
      const existing = existingMap.get(log.id);
      if (existing) {
        if (existing.syncStatus === "pending") continue;
        if (existing.deletedAt && !log.deletedAt) continue;
        const localTime = existing.updatedAt
          ? new Date(existing.updatedAt).getTime()
          : 0;
        const incomingTime = log.updatedAt
          ? new Date(log.updatedAt).getTime()
          : 0;
        if (localTime > incomingTime) continue;
      }
      toPut.push({
        ...log,
        syncStatus: log.syncStatus ?? "synced",
        titleId: log.title.id,
        updatedAt: log.updatedAt ?? nowIso(),
      });
    }
    if (toPut.length > 0) await db.logs.bulkPut(toPut);
    requireLogCacheOwner(userId, deviceId);
  });
}

export async function upsertHistoryLocal(
  items: WatchLogHistory[],
  userId = getUserId(),
) {
  const deviceId = getDeviceId();
  requireLogCacheOwner(userId, deviceId);
  if (items.length === 0) return;
  await db.transaction("rw", db.history, async () => {
    await db.history.bulkPut(items);
    requireLogCacheOwner(userId, deviceId);
  });
}

export async function listLogsLocal(params: {
  limit?: number;
  status?: WatchLog["status"];
  origin?: WatchLog["origin"];
  ott?: string;
  place?: WatchLog["place"];
  occasion?: WatchLog["occasion"];
  contentType?: "video" | "book";
  sortBy?: "watchedAt" | "history";
  query?: string;
}) {
  const {
    limit,
    status,
    origin,
    ott,
    place,
    occasion,
    contentType,
    sortBy,
    query,
  } = params;
  const normalizedQuery = query?.trim().toLowerCase();
  const ottList = ott?.includes(",")
    ? ott
        .split(",")
        .map((v) => v.trim())
        .filter(Boolean)
    : null;
  const orderField = sortBy === "history" ? "updatedAt" : "watchedAt";
  let coll = db.logs.orderBy(orderField).reverse();
  coll = coll.filter((l) => {
    if (l.deletedAt) return false;
    if (contentType === "book" && l.title?.type !== "book") return false;
    if (contentType === "video" && l.title?.type === "book") return false;
    if (status && l.status !== status) return false;
    if (origin && l.origin !== origin) return false;
    if (place && l.place !== place) return false;
    if (occasion && l.occasion !== occasion) return false;
    if (ottList) {
      if (!l.ott) return false;
      const v = l.ott.toLowerCase();
      if (!ottList.some((o) => v.includes(o.toLowerCase()))) return false;
    } else if (ott) {
      if (l.ott && !l.ott.toLowerCase().includes(ott.toLowerCase()))
        return false;
      if (!l.ott) return false;
    }
    if (normalizedQuery) {
      const haystack = [
        l.title?.name,
        l.title?.author,
        l.title?.publisher,
        l.note,
        l.ott,
      ]
        .filter((value): value is string => Boolean(value?.trim()))
        .join(" ")
        .toLowerCase();
      if (!haystack.includes(normalizedQuery)) return false;
    }
    return true;
  });
  if (typeof limit === "number") {
    return coll.limit(limit).toArray();
  }
  return coll.toArray();
}

export async function listAllLogsLocal() {
  const items = await db.logs.orderBy("watchedAt").reverse().toArray();
  return items.filter((l) => !l.deletedAt);
}

export async function getTitleLocal(id: string) {
  return db.titles.get(id);
}

export async function removeTitleLocal(id: string) {
  await db.titles.delete(id);
}

export async function listLogsByTitleLocal(titleId: string, limit: number) {
  return db.logs
    .where("titleId")
    .equals(titleId)
    .reverse()
    .filter((log) => !log.deletedAt)
    .limit(limit)
    .toArray();
}

/** A sync pull may replace a temporary title and merge its log into an older log. */
export async function resolveLogLocal(logId: string, title: Title) {
  const exact = await db.logs.get(logId);
  if (exact && !exact.deletedAt) return exact;
  const canonical =
    title.provider && title.providerId
      ? await findTitleByProvider(title.provider, title.providerId, title)
      : await getTitleLocal(title.id);
  if (!canonical) return undefined;
  const logs = await db.logs
    .where("titleId")
    .equals(canonical.id)
    .filter((log) => !log.deletedAt)
    .sortBy("updatedAt");
  return logs.at(-1);
}

export async function listHistoryLocal(logId: string, limit: number) {
  const items = await db.history.where("logId").equals(logId).toArray();
  return items
    .sort((a, b) => {
      const aTime = new Date(a.recordedAt).getTime();
      const bTime = new Date(b.recordedAt).getTime();
      return bTime - aTime;
    })
    .slice(0, limit);
}

export async function updateLogLocal(id: string, updates: Partial<WatchLog>) {
  const existing = await db.logs.get(id);
  if (!existing) return;
  const merged: LocalWatchLog = {
    ...existing,
    ...updates,
    title: updates.title ?? existing.title,
    titleId: updates.title ? updates.title.id : existing.titleId,
    updatedAt: nowIso(),
  };
  await db.logs.put(merged);
}

export async function setLogSyncStatus(
  id: string,
  status: WatchLog["syncStatus"],
) {
  await db.logs.update(id, { syncStatus: status });
}

export async function removeLogLocal(id: string) {
  await db.logs.delete(id);
}

export async function markLogDeleted(
  id: string,
  deletedAt?: string,
  updatedAt?: string,
) {
  const item = await db.logs.get(id);
  if (!item) return;
  await db.logs.put({
    ...item,
    deletedAt: deletedAt ?? nowIso(),
    updatedAt: updatedAt ?? nowIso(),
  });
}

export async function enqueueDeleteLog(
  logId: string,
  deletedAt?: string,
  updatedAt?: string,
) {
  const item: OutboxItem = {
    id: safeUUID(),
    type: "delete_log",
    userId: getUserId() ?? undefined,
    logId,
    payload: {
      log: {
        id: logId,
        op: "delete",
        deletedAt: deletedAt ?? nowIso(),
        updatedAt: updatedAt ?? nowIso(),
      },
    },
    createdAt: nowIso(),
    attempts: 0,
    lastError: null,
  };
  await db.outbox.put(item);
}

export async function deleteLog(id: string) {
  const now = nowIso();
  await markLogDeleted(id, now, now);
  await enqueueDeleteLog(id, now, now);
}

export async function removeLogsByTitleExcept(
  titleId: string,
  keepId: string,
  pendingIds: ReadonlySet<string>,
) {
  await db.transaction("rw", [db.logs, db.history], async () => {
    const logs = await db.logs.where("titleId").equals(titleId).toArray();
    const ids = logs
      .filter(
        (l) =>
          l.id !== keepId &&
          !l.deletedAt &&
          !pendingIds.has(l.id) &&
          l.syncStatus !== "pending",
      )
      .map((l) => l.id);
    if (ids.length === 0) return;
    // Offline edits belong to the kept record after the server merges its ID.
    await db.history.where("logId").anyOf(ids).modify({ logId: keepId });
    await db.logs.bulkDelete(ids);
  });
}

export function getUserId() {
  if (typeof localStorage === "undefined") return null;
  return localStorage.getItem("watchlog.userId");
}

export function setUserId(userId: string) {
  if (typeof localStorage === "undefined") return;
  localStorage.setItem("watchlog.userId", userId);
}

export function getDeviceId() {
  if (typeof localStorage === "undefined") return null;
  return localStorage.getItem("watchlog.deviceId");
}

export function setDeviceId(deviceId: string) {
  if (typeof localStorage === "undefined") return;
  localStorage.setItem("watchlog.deviceId", deviceId);
}

export function getPairingCode() {
  if (typeof localStorage === "undefined") return null;
  return localStorage.getItem("watchlog.pairingCode");
}

export function setPairingCode(code: string) {
  if (typeof localStorage === "undefined") return;
  localStorage.setItem("watchlog.pairingCode", code);
}

export function getAnalyticsClientId() {
  if (typeof localStorage === "undefined") return null;
  return localStorage.getItem("watchlog.analytics.clientId");
}

export function setAnalyticsClientId(clientId: string) {
  if (typeof localStorage === "undefined") return;
  localStorage.setItem("watchlog.analytics.clientId", clientId);
}

export function ensureAnalyticsClientId() {
  const existing = getAnalyticsClientId();
  if (existing) return existing;
  const next = safeUUID();
  setAnalyticsClientId(next);
  return next;
}

export function getCachedUserProfile(): UserProfile | null {
  if (typeof localStorage === "undefined") return null;
  try {
    const raw = localStorage.getItem(PROFILE_CACHE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as UserProfile;
    return parsed?.userId ? parsed : null;
  } catch {
    return null;
  }
}

export function setCachedUserProfile(profile: UserProfile | null) {
  if (typeof localStorage === "undefined") return;
  if (!profile) {
    localStorage.removeItem(PROFILE_CACHE_KEY);
    return;
  }
  localStorage.setItem(PROFILE_CACHE_KEY, JSON.stringify(profile));
}

export function isProfilePromptDismissed() {
  if (typeof localStorage === "undefined") return false;
  return localStorage.getItem(PROFILE_PROMPT_DISMISSED_KEY) === "true";
}

export function dismissProfilePrompt() {
  if (typeof localStorage === "undefined") return;
  localStorage.setItem(PROFILE_PROMPT_DISMISSED_KEY, "true");
}

export function clearUserProfileState() {
  if (typeof localStorage === "undefined") return;
  localStorage.removeItem(PROFILE_CACHE_KEY);
  localStorage.removeItem(PROFILE_PROMPT_DISMISSED_KEY);
}

async function clearRecordCache(device?: DeviceIdentity) {
  return db.transaction(
    "rw",
    [db.titles, db.logs, db.history, db.outbox, db.bookClassifications],
    async () => {
      if (device && !isCurrentDevice(device)) return false;
      await db.titles.clear();
      await db.logs.clear();
      await db.history.clear();
      await db.bookClassifications.clear();
      if (device) {
        // Keep unsent work tied to the account whose device was disconnected.
        const owner =
          localStorage.getItem("watchlog.lastSyncUserId") ?? device.userId;
        await db.outbox
          .filter((item) => !item.userId)
          .modify({ userId: owner });
        if (!isCurrentDevice(device))
          throw new Error("The active device changed during disconnect");
      } else {
        await db.outbox.clear();
      }
      return true;
    },
  );
}

function forgetDevice() {
  if (typeof localStorage === "undefined") return;
  localStorage.removeItem("watchlog.userId");
  localStorage.removeItem("watchlog.deviceId");
  localStorage.removeItem("watchlog.pairingCode");
  localStorage.removeItem("watchlog.analytics.clientId");
  localStorage.removeItem("watchlog.lastSyncAt");
  localStorage.removeItem("watchlog.lastSyncUserId");
  localStorage.removeItem(LOG_CACHE_CHECKPOINT_KEY);
  localStorage.removeItem(DISCONNECTED_DEVICE_KEY);
  clearUserProfileState();
  if (typeof window !== "undefined")
    window.dispatchEvent(new CustomEvent("auth:revoked"));
}

export async function resetLocalState() {
  await clearRecordCache();
  forgetDevice();
}

export function disconnectLocalDevice(
  device: DeviceIdentity,
): Promise<boolean> {
  if (!isCurrentDevice(device)) return Promise.resolve(false);
  if (disconnecting?.device.deviceId === device.deviceId)
    return disconnecting.work;
  const pending = isDeviceDisconnectPending();
  // A reopened page can finish the cleanup after the server accepted the unlink.
  localStorage.setItem(DISCONNECTED_DEVICE_KEY, device.deviceId);
  const work = clearRecordCache(device)
    .then((cleared) => {
      if (!cleared || !isCurrentDevice(device)) return false;
      forgetDevice();
      return true;
    })
    .finally(() => {
      if (disconnecting?.work === work) disconnecting = null;
    });
  disconnecting = { device, work };
  if (!pending && typeof window !== "undefined")
    window.dispatchEvent(new CustomEvent("auth:changed"));
  return work;
}

export async function resumeLocalDeviceDisconnect() {
  const device = getDeviceIdentity();
  if (device && isDeviceDisconnectPending())
    await disconnectLocalDevice(device);
}

export async function findTitleByProvider(
  provider: string,
  providerId: string,
  edition: Pick<Title, "isbn10" | "isbn13"> = {},
) {
  // Keep each initial-sync lookup limited to rows with the requested provider ID.
  const exact = await db.titles
    .where("providerId")
    .equals(providerId)
    .and((title) => title.provider === provider)
    .first();
  if (
    exact ||
    (provider !== "KAKAO" &&
      provider !== "NAVER" &&
      provider !== "GOOGLE_BOOKS")
  )
    return exact;
  const isbn13 = normalizeBookIsbn13({ ...edition, provider, providerId });
  if (!isbn13) return undefined;
  return db.titles
    .where("type")
    .equals("book")
    .and((title) => !title.deletedAt && normalizeBookIsbn13(title) === isbn13)
    .first();
}

export async function remapLogsForTitle(
  oldTitleId: string,
  nextTitle: Title,
  pendingIds: ReadonlySet<string>,
) {
  const all = await db.logs.where("titleId").equals(oldTitleId).toArray();
  const logs = all.filter(
    (log) => !pendingIds.has(log.id) && log.syncStatus !== "pending",
  );
  const updated = logs.map((l) => ({
    ...l,
    titleId: nextTitle.id,
    title: nextTitle,
  }));
  await db.logs.bulkPut(updated);
  return logs.length === all.length;
}

export async function enqueueCreateLog(
  local: WatchLog,
  payload: {
    logId: string;
    titleId: string;
    updatedAt: string;
    log: Record<string, unknown>;
    title?: Record<string, unknown>;
  },
  beforeWrite?: () => void,
) {
  const item: OutboxItem = {
    id: safeUUID(),
    type: "create_log",
    userId: getUserId() ?? undefined,
    localLogId: payload.logId,
    payload,
    createdAt: nowIso(),
    attempts: 0,
    lastError: null,
  };
  return db.transaction("rw", db.logs, db.titles, db.outbox, async () => {
    // A book can reach the cache between loading suggestions and saving the
    // draft. Do not replace an existing edition with sparse search metadata.
    const cached =
      local.title.type === "book"
        ? await db.titles.get(local.title.id)
        : undefined;
    let saved = local;
    if (cached?.type === "book" && !cached.deletedAt) {
      // A pull contains the canonical timestamp and full bibliography. Legacy
      // local stubs may just bind an ISBN to a local ID, without a timestamp.
      const title = cached.updatedAt
        ? { ...local.title, ...cached }
        : {
            ...local.title,
            author: cached.author ?? local.title.author,
            publisher: cached.publisher ?? local.title.publisher,
            isbn10: cached.isbn10 ?? local.title.isbn10,
            isbn13: cached.isbn13 ?? local.title.isbn13,
            pubdate: cached.pubdate ?? local.title.pubdate,
          };
      saved = { ...local, title };
      if (payload.title) {
        // A matching local ID alone does not prove that a server row exists.
        // Resolve this at sync time, without blocking the offline transaction.
        const { id, updatedAt, ...metadata } = title;
        item.payload = {
          ...payload,
          verifyBook: true,
          title: {
            id,
            op: "upsert",
            updatedAt: updatedAt ?? payload.updatedAt,
            payload: metadata,
          },
        };
      }
    }
    beforeWrite?.();
    await upsertLogLocal(saved);
    beforeWrite?.();
    await db.outbox.put(item);
    beforeWrite?.();
    return saved;
  });
}

async function enqueueUpdateLog(
  logId: string,
  payload: LogEditChange,
  followup: boolean,
  createdAt: string,
) {
  const item: OutboxItem = {
    id: safeUUID(),
    type: "update_log",
    phase: followup ? "followup" : undefined,
    userId: getUserId() ?? undefined,
    logId,
    payload: {
      log: payload,
    },
    createdAt,
    attempts: 0,
    lastError: null,
  };
  await db.outbox.put(item);
}

type LogEditChange = Record<string, unknown> & {
  updatedAt: string;
  payload: Record<string, unknown>;
};

type QueuedLogPayload = Record<string, unknown> & { log?: LogEditChange };
type FeelingChange = { rating: number | null; clearRating: boolean };

function queuedLogPayload(item: OutboxItem): QueuedLogPayload | undefined {
  if (!item.payload || typeof item.payload !== "object") return undefined;
  return item.payload as QueuedLogPayload;
}

function queuedFeeling(change?: LogEditChange): FeelingChange | undefined {
  const { rating, clearRating } = change?.payload ?? {};
  if (clearRating === true && rating === null) return { rating, clearRating };
  // Older queues also contain rating snapshots on unrelated edits.
  if (clearRating === false && typeof rating === "number") {
    return { rating, clearRating };
  }
}

function afterTimestamp(timestamp: string, previous?: string) {
  const previousMs = Date.parse(previous ?? "");
  return previousMs >= Date.parse(timestamp)
    ? new Date(previousMs + 1).toISOString()
    : timestamp;
}

async function updatePendingCreatePayload(
  pending: OutboxItem | undefined,
  change: LogEditChange,
  followup: boolean,
) {
  if (!pending) return false;
  const previous = queuedLogPayload(pending);
  if (!previous) return false;
  const fields = previous.log?.payload;
  const payload = { ...change.payload };
  if (fields?.titleId && !payload.titleId) payload.titleId = fields.titleId;
  if (fields?.rating !== undefined && payload.rating === undefined) {
    payload.rating = fields.rating;
  }
  // An offline note edit can fold into an unsent season change. Omitting
  // the flag would make the server retain the previous season's episode.
  if (fields?.replaceSeason === true && !payload.replaceSeason) {
    payload.replaceSeason = true;
    for (const key of ["seasonNumber", "episodeNumber", "seasonPosterUrl", "seasonYear"]) {
      if (!(key in payload)) payload[key] = fields[key];
    }
  }
  await db.outbox.update(pending.id, {
    payload: { ...previous, log: { ...change, payload } },
    phase: followup ? "followup" : undefined,
  });
  return true;
}

// Publish the draft, its exact wire operation and its history in one commit.
// A pull in another tab can observe either side of a save, never half of it.
export async function saveLogEdit(
  log: WatchLog,
  change: LogEditChange,
  history: WatchLogHistory,
  feeling?: FeelingScore | null,
  beforeWrite?: () => void,
) {
  const userId = getUserId();
  return db.transaction(
    "rw",
    db.titles,
    db.logs,
    db.outbox,
    db.history,
    async () => {
      beforeWrite?.();
      const legacyOwner =
        typeof localStorage === "undefined"
          ? userId
          : (localStorage.getItem("watchlog.lastSyncUserId") ?? userId);
      const pending = await db.outbox
        .orderBy("createdAt")
        .filter(
          (row) =>
            (row.userId ?? legacyOwner) === userId && outboxLogId(row) === log.id,
        )
        .toArray();
      const last = pending.at(-1);
      const followup = pending.some((row) => !!row.phase);
      let intent: FeelingChange | undefined =
        feeling === undefined
          ? undefined
          : { rating: feeling, clearRating: feeling === null };
      if (intent) {
        // Keep the exact payload of an operation that may already have reached the server.
        for (const row of pending) {
          if (row.type !== "update_log" || row.phase || row.attempts) continue;
          const previous = queuedLogPayload(row);
          const previousLog = previous?.log;
          if (!previousLog || !queuedFeeling(previousLog)) continue;
          const payload = { ...previousLog.payload };
          delete payload.rating;
          delete payload.clearRating;
          await db.outbox.update(row.id, {
            payload: { ...previous, log: { ...previousLog, payload } },
          });
        }
      } else {
        const latest = pending.findLast((row) =>
          queuedFeeling(queuedLogPayload(row)?.log),
        );
        intent = latest && queuedFeeling(queuedLogPayload(latest)?.log);
      }
      const next = intent
        ? {
            ...change,
            updatedAt: afterTimestamp(
              change.updatedAt,
              last && queuedLogPayload(last)?.log?.updatedAt,
            ),
            payload: { ...change.payload, ...intent },
          }
        : change;
      const current = await db.logs.get(log.id);
      const rating = feeling !== undefined ? feeling : current ? current.rating : log.rating;
      const saved = { ...log, rating, updatedAt: next.updatedAt };
      await upsertTitleLocal(log.title);
      await db.logs.put({
        ...saved,
        titleId: log.title.id,
      });
      const create = pending.find((row) => row.type === "create_log");
      if (!(await updatePendingCreatePayload(create, next, followup))) {
        await enqueueUpdateLog(
          log.id,
          next,
          followup,
          afterTimestamp(nowIso(), last?.createdAt),
        );
      }
      await upsertHistoryLocal([{ ...history, rating }]);
      beforeWrite?.();
      if (getUserId() !== userId)
        throw new Error("The active account changed during save");
      return saved;
    },
  );
}

/** The pairing API explicitly merges the previous account into the destination. */
export async function transferPairedOutbox(
  oldUserId: string | null,
  userId: string,
  checkSource: () => void,
) {
  if (!oldUserId) return;
  await db.transaction("rw", db.outbox, async () => {
    checkSource();
    const legacyOwner =
      localStorage.getItem("watchlog.lastSyncUserId") ?? oldUserId;
    await db.outbox
      .filter((item) => (item.userId ?? legacyOwner) === oldUserId)
      .modify({ userId });
    checkSource();
  });
}

export function outboxLogId(item: OutboxItem) {
  return item.type === "create_log" ? item.localLogId : item.logId;
}

export async function listOutbox() {
  return db.outbox.orderBy("createdAt").toArray();
}

export async function listCurrentOutbox() {
  const userId = getUserId();
  const legacyOwner = localStorage.getItem("watchlog.lastSyncUserId") ?? userId;
  return (await listOutbox()).filter(
    (item) => (item.userId ?? legacyOwner) === userId,
  );
}

export async function removeOutboxItem(id: string) {
  await db.outbox.delete(id);
}

export async function recordOutboxError(id: string, message: string) {
  const item = await db.outbox.get(id);
  if (!item) return;
  await db.outbox.update(id, {
    attempts: (item.attempts ?? 0) + 1,
    lastError: message,
  });
}

export async function countLogsLocal() {
  return db.logs.filter((log) => !log.deletedAt).count();
}
