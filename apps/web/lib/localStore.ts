import { normalizeBookIsbn13 } from "./bookshelf";
import { db, type DetachedRecord, type LocalWatchLog, type LocalWatchLogHistory, type OutboxItem } from "./db";
import { LocalDataUnavailable, waitForLocalData } from "./localDataDeadline";
import { compareRecordVersions } from "./recordDate";
import type { Title, UserProfile, WatchLog, WatchLogHistory } from "./types";
import { type FeelingScore, safeUUID } from "./utils";

const PROFILE_CACHE_KEY = "watchlog.profile.v1";
const PROFILE_PROMPT_DISMISSED_KEY = "watchlog.profilePromptDismissed";
export const LOG_CACHE_CHECKPOINT_KEY = "watchlog.logCacheCheckpoint.v1";
const DISCONNECTED_DEVICE_KEY = "watchlog.deviceDisconnectPending.v1";
const DISCONNECT_CONTEXT_KEY = "watchlog.deviceDisconnectContext.v1";

export type DeviceIdentity = { userId: string; deviceId: string };
type PendingDisconnect = { device: DeviceIdentity; marker: string | null; context: string | null };
let disconnecting: { pending: PendingDisconnect; work: Promise<boolean> } | null = null;

export function getDeviceIdentity(): DeviceIdentity | null {
  const userId = getUserId();
  const deviceId = getDeviceId();
  return userId && deviceId ? { userId, deviceId } : null;
}

export function isCurrentDevice(device: DeviceIdentity) {
  return getUserId() === device.userId && getDeviceId() === device.deviceId;
}

function storedIdentity(value: string | null): DeviceIdentity | undefined {
  try {
    const parsed = JSON.parse(value ?? "null");
    if (typeof parsed?.userId === "string" && parsed.userId &&
      typeof parsed.deviceId === "string" && parsed.deviceId) return parsed;
  } catch {
    return;
  }
}

function getPendingDisconnect(): PendingDisconnect | "unverified" | null {
  if (typeof localStorage === "undefined") return null;
  const userId = getUserId();
  const deviceId = getDeviceId();
  const marker = localStorage.getItem(DISCONNECTED_DEVICE_KEY);
  const context = localStorage.getItem(DISCONNECT_CONTEXT_KEY);
  const saved = storedIdentity(context);
  const pendingId = marker ?? saved?.deviceId;
  if (pendingId && (!deviceId || pendingId === deviceId)) {
    const approved = storedIdentity(localStorage.getItem("watchlog.aiConfirmedBrowser.v1"));
    const identity = saved?.deviceId === pendingId
      ? saved
      : deviceId && userId
        ? { userId, deviceId }
        : approved?.deviceId === pendingId ? approved : undefined;
    if (!identity || (userId && userId !== identity.userId)) return "unverified";
    return { device: identity, marker, context };
  }
  if ((!userId || !deviceId) && (userId || deviceId || getPairingCode())) return "unverified";
  return null;
}

export function isDeviceDisconnectPending() {
  return getPendingDisconnect() !== null;
}

function matchesDisconnect(pending: PendingDisconnect) {
  const current = getPendingDisconnect();
  return current !== null && current !== "unverified" &&
    current.marker === pending.marker && current.context === pending.context &&
    current.device.userId === pending.device.userId && current.device.deviceId === pending.device.deviceId;
}

export function isLocalRecordCacheProtected() {
  if (isDeviceDisconnectPending()) return true;
  if (typeof localStorage === "undefined") return false;
  // A late cleanup may have lost its session while still owning the shared cache.
  // A newer cache already confirmed for the current account remains usable.
  const pending = storedIdentity(localStorage.getItem(DISCONNECT_CONTEXT_KEY));
  const userId = getUserId();
  return !!pending && pending.userId !== userId &&
    localStorage.getItem("watchlog.lastSyncUserId") !== userId;
}

export function getLocalRecordScopeKey() {
  return JSON.stringify([getUserId(), getDeviceId(), isLocalRecordCacheProtected()]);
}

async function readLocalRecords<T>(read: () => Promise<T>, unavailable: T) {
  const scope = getLocalRecordScopeKey();
  if (isLocalRecordCacheProtected()) return unavailable;
  const result = await read();
  return getLocalRecordScopeKey() === scope ? result : unavailable;
}

export function subscribeToDeviceChanges(listener: () => void) {
  const events = ["auth:changed", "auth:revoked"];
  function onStorage(event: StorageEvent) {
    if (
      event.key === null ||
      [
        "watchlog.userId",
        "watchlog.deviceId",
        "watchlog.pairingCode",
        DISCONNECTED_DEVICE_KEY,
        DISCONNECT_CONTEXT_KEY,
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
    cachedFor: getUserId() ?? undefined,
  };
  await db.logs.put(local);
}

function requireLogCacheOwner(userId: string | null, deviceId: string | null) {
  if (
    userId !== getUserId() ||
    deviceId !== getDeviceId() ||
    isLocalRecordCacheProtected()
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
        cachedFor: userId ?? undefined,
      });
    }
    if (toPut.length > 0) await db.logs.bulkPut(toPut);
    requireLogCacheOwner(userId, deviceId);
  });
}

export async function upsertHistoryLocal(
  items: WatchLogHistory[],
  userId = getUserId(),
  deviceId = getDeviceId(),
  source?: "server",
) {
  requireLogCacheOwner(userId, deviceId);
  if (items.length === 0) return;
  await db.transaction("rw", db.history, async () => {
    requireLogCacheOwner(userId, deviceId);
    const server = source === "server";
    const previous = server ? await db.history.bulkGet(items.map(({ id }) => id)) : [];
    await db.history.bulkPut(items.map((item, index) => ({
      ...item,
      cachedFor: userId ?? undefined,
      cachedFromServer: server || undefined,
      recoveredFor: previous[index]?.logId === item.logId && previous[index]?.recoveredFor === userId
        ? previous[index]?.recoveredFor
        : undefined,
    })));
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
    return readLocalRecords(() => coll.limit(limit).toArray(), []);
  }
  return readLocalRecords(() => coll.toArray(), []);
}

export async function listAllLogsLocal() {
  return readLocalRecords(() => db.logs.orderBy("watchedAt").reverse().filter((log) => !log.deletedAt).toArray(), []);
}

export function readCalendarLogsLocal(firstDay: string, pastLastDay: string) {
  const owner = getUserId();
  return readLocalRecords(() => db.transaction("r", db.logs, db.outbox, async () => {
    const pending = new Set((await listCurrentOutbox()).map(outboxLogId));
    const records = await db.logs.where("watchedAt")
      .between(firstDay, pastLastDay, true, false)
      .filter((log) => !log.deletedAt && (!log.cachedFor || log.cachedFor === owner))
      .toArray();
    return { records, pending };
  }), { records: [], pending: new Set<string>() });
}

export async function getTitleLocal(id: string) {
  return readLocalRecords(() => db.titles.get(id), undefined);
}

export async function removeTitleLocal(id: string) {
  await db.titles.delete(id);
}

export function listLogsByTitleLocal(titleId: string, limit: number) {
  return readLocalRecords(() => db.logs
    .where("titleId")
    .equals(titleId)
    .reverse()
    .filter((log) => !log.deletedAt)
    .limit(limit)
    .toArray(), []);
}

export function getTitleLogLocal(titleId: string, logId: string) {
  const owner = getUserId();
  return readLocalRecords(async () => {
    const log = await db.logs.get(logId);
    return log?.titleId === titleId && !log.deletedAt &&
      (!log.cachedFor || log.cachedFor === owner) ? log : undefined;
  }, undefined);
}

/** A sync pull may replace a temporary title and merge its log into an older log. */
export function resolveLogLocal(logId: string, title: Title) {
  return readLocalRecords(async () => {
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
  }, undefined);
}

function newestHistory<T extends WatchLogHistory>(items: T[], limit: number) {
  return items.sort((a, b) => Date.parse(b.recordedAt) - Date.parse(a.recordedAt)).slice(0, limit);
}

export async function listHistoryLocal(logId: string, limit: number) {
  const owner = getUserId();
  const items = await readLocalRecords(() => db.history.where("logId").equals(logId)
    .filter((revision) => !revision.recoveredFor || revision.recoveredFor === owner)
    .toArray(), []);
  const recovered = items.filter((revision) => revision.recoveredFor === owner);
  const server = items.filter((revision) => revision.cachedFromServer && revision.cachedFor === owner);
  if (!recovered.length || !server.length) return newestHistory(items, limit);
  return newestHistory([
    ...items.filter((revision) => revision.recoveredFor !== owner || revision.cachedFromServer),
    ...historyWithoutServerCopies(recovered, server),
  ], limit);
}

function historySnapshot(history: WatchLogHistory | WatchLog) {
  return JSON.stringify([
    history.status, history.rating ?? null, history.note || null, history.spoiler, history.ott || null,
    history.seasonNumber ?? null, history.episodeNumber ?? null, history.seasonPosterUrl || null,
    history.seasonYear ?? null, history.origin ?? "LOG", Date.parse(history.watchedAt),
    history.place || null, history.occasion || null,
  ]);
}

function historyWithoutServerCopies(recovered: LocalWatchLogHistory[], server: WatchLogHistory[]) {
  const serverIds = new Set(server.map(({ id }) => id));
  const recoveredIds = new Set(recovered.map(({ id }) => id));
  const snapshots = new Map<string, number>();
  for (const entry of server) {
    if (recoveredIds.has(entry.id)) continue;
    const key = historySnapshot(entry);
    snapshots.set(key, (snapshots.get(key) ?? 0) + 1);
  }
  // The server timestamps a replay at receipt and assigns a new history ID.
  // Give exact acknowledgements priority over other recovered snapshots.
  const candidates = newestHistory(recovered, recovered.length).map((entry) => {
    const edit = entry.acknowledgedEdit;
    return { entry, serverRating: edit && edit.userId === entry.recoveredFor ? edit.serverRating : undefined };
  });
  candidates.sort((a, b) => Number(b.serverRating !== undefined) - Number(a.serverRating !== undefined));
  return candidates.filter(({ entry, serverRating }) => {
    if (serverIds.has(entry.id)) return false;
    const key = historySnapshot(serverRating === undefined ? entry : { ...entry, rating: serverRating });
    const count = snapshots.get(key) ?? 0;
    if (count) snapshots.set(key, count - 1);
    return count === 0;
  }).map(({ entry }) => entry);
}

export function listHistoryWithRecoveredLocal(
  logId: string,
  server: WatchLogHistory[],
  limit: number,
) {
  return readLocalRecords(async () => {
    const userId = getUserId();
    const recovered = await db.history.where("logId").equals(logId)
      .filter((revision) => !!userId && revision.recoveredFor === userId)
      .toArray();
    if (!recovered.length) return server;
    return newestHistory([...server, ...historyWithoutServerCopies(recovered, server)], limit);
  }, []);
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
  representative: Pick<WatchLog, "id" | "updatedAt" | "rating">,
  pendingIds: ReadonlySet<string>,
) {
  const userId = getUserId();
  if (!userId) return;
  await db.transaction("rw", [db.logs, db.history], async () => {
    const aliases = await db.logs.where("titleId").equals(titleId)
      .filter(
        (l) =>
          l.id !== representative.id &&
          l.cachedFor === userId &&
          !l.deletedAt &&
          !pendingIds.has(l.id) &&
          l.syncStatus !== "pending",
      )
      .toArray();
    await mergeLocalLogAliases(aliases, representative, userId);
  });
}

/** The caller has verified the representative and holds the local sync transaction. */
export async function mergeLocalLogAliases(
  aliases: LocalWatchLog[],
  representative: Pick<WatchLog, "id" | "updatedAt" | "rating">,
  userId: string,
) {
  if (!aliases.length) return;
  const owners = new Map(aliases.map((row) => [row.id, row.cachedFor]));
  const ids = [...owners.keys()];
  await db.history.where("logId").anyOf(ids).modify((revision) => {
    const owner = revision.recoveredFor ?? revision.cachedFor;
    if (owner && owner !== userId && owner !== owners.get(revision.logId)) return;
    revision.logId = representative.id;
    revision.cachedFor = userId;
    revision.recoveredFor = userId;
    delete revision.cachedFromServer;
    const edit = revision.acknowledgedEdit;
    if (edit?.userId === userId && compareRecordVersions(edit.version, representative.updatedAt) === 0) {
      // Omitted feeling stays at the destination's value. Keep the original
      // snapshot and use the verified server value only to compare this edit.
      revision.acknowledgedEdit = { ...edit, serverRating: representative.rating ?? null };
    }
  });
  await db.logs.bulkDelete(ids);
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

async function detachRecords(device: DeviceIdentity) {
  // A legacy row can be attributed only when the saved cache belongs to this account.
  const lastSyncUser = localStorage.getItem("watchlog.lastSyncUserId");
  const owners = new Map<string, Set<string>>();
  for (const item of await db.outbox.toArray()) {
    const id = outboxLogId(item);
    const owner = item.detachedFor ?? item.userId ??
      (!item.ownershipUnverified && lastSyncUser === device.userId ? device.userId : "");
    const candidates = owners.get(id) ?? new Set<string>();
    candidates.add(owner);
    owners.set(id, candidates);
    if (!owner) await db.outbox.update(item.id, { ownershipUnverified: true });
    else if (item.detachedFor !== owner || item.userId !== owner)
      await db.outbox.update(item.id, { userId: owner, detachedFor: owner });
  }

  const ids = [...owners.keys()];
  const drafts = await db.logs.bulkGet(ids);
  const history = ids.length ? await db.history.where("logId").anyOf(ids).toArray() : [];
  const records = new Map<string, DetachedRecord>();
  function archived(userId: string, logId: string) {
    const key = JSON.stringify([userId, logId]);
    let record = records.get(key);
    if (!record) {
      record = { userId, logId, history: [] };
      records.set(key, record);
    }
    return record;
  }
  function cacheOwner(logId: string, cachedFor: string | undefined) {
    const candidates = owners.get(logId);
    // A known local owner takes precedence over an unidentified legacy entry.
    if (cachedFor && candidates?.has(cachedFor)) return cachedFor;
    if (!cachedFor && candidates?.size === 1) return [...candidates][0];
    // Keep ambiguous data quarantined. An active account never has a blank ID.
    return "";
  }
  for (const draft of drafts) {
    if (draft) archived(cacheOwner(draft.id, draft.cachedFor), draft.id).draft = draft;
  }
  for (const revision of history) {
    const userId = revision.recoveredFor ?? cacheOwner(revision.logId, revision.cachedFor);
    archived(userId, revision.logId).history.push(revision);
  }
  // Recovered intermediate edits can remain local even after the next sync.
  await db.history.filter((revision) => !!revision.recoveredFor && !owners.has(revision.logId))
    .each((revision) => archived(revision.recoveredFor!, revision.logId).history.push(revision));

  if (!records.size) return;
  const snapshots = [...records.values()];
  const previous = await db.detachedRecords.bulkGet(snapshots.map(({ userId, logId }) => [userId, logId]));
  await db.detachedRecords.bulkPut(snapshots.map((record, index) => {
    const old = previous[index];
    const byId = new Map(old?.history.map((revision) => [revision.id, revision]));
    for (const revision of record.history) byId.set(revision.id, revision);
    return { ...record, draft: record.draft ?? old?.draft, history: [...byId.values()] };
  }));
}

async function clearRecordCache(pending?: PendingDisconnect) {
  return db.transaction(
    "rw",
    [db.titles, db.logs, db.history, db.outbox, db.bookClassifications, db.detachedRecords],
    async () => {
      if (pending && !matchesDisconnect(pending)) return false;
      if (pending) await detachRecords(pending.device);
      else {
        await db.outbox.clear();
        await db.detachedRecords.clear();
      }
      await db.titles.clear();
      await db.logs.clear();
      await db.history.clear();
      await db.bookClassifications.clear();
      if (pending && !matchesDisconnect(pending))
        throw new Error("The active device changed during disconnect");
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
  clearUserProfileState();
  localStorage.removeItem(DISCONNECTED_DEVICE_KEY);
  localStorage.removeItem(DISCONNECT_CONTEXT_KEY);
  window.dispatchEvent(new CustomEvent("auth:revoked"));
}

export async function resetLocalState() {
  await clearRecordCache();
  forgetDevice();
}

function completeDeviceDisconnect(pending: PendingDisconnect): Promise<boolean> {
  if (disconnecting && matchesDisconnect(disconnecting.pending)) return disconnecting.work;
  const work = clearRecordCache(pending)
    .then((cleared) => {
      if (!cleared || !matchesDisconnect(pending)) return false;
      forgetDevice();
      return true;
    })
    .finally(() => {
      if (disconnecting?.work === work) disconnecting = null;
    });
  disconnecting = { pending, work };
  return work;
}

export async function disconnectLocalDevice(device: DeviceIdentity): Promise<boolean> {
  if (!isCurrentDevice(device)) return false;
  const existing = getPendingDisconnect();
  if (existing === "unverified") throw new LocalDataUnavailable();
  if (existing) return waitForLocalData(completeDeviceDisconnect(existing));
  const context = JSON.stringify({ ...device, attempt: safeUUID() });
  localStorage.setItem(DISCONNECT_CONTEXT_KEY, context);
  localStorage.setItem(DISCONNECTED_DEVICE_KEY, device.deviceId);
  const work = completeDeviceDisconnect({ device, marker: device.deviceId, context });
  window.dispatchEvent(new CustomEvent("auth:changed"));
  return waitForLocalData(work);
}

export async function resumeLocalDeviceDisconnect() {
  const pending = getPendingDisconnect();
  if (pending === "unverified") throw new LocalDataUnavailable();
  if (pending) await waitForLocalData(completeDeviceDisconnect(pending));
}

export async function hasRecoveryFor(userId: string) {
  return await db.detachedRecords.where("userId").equals(userId).count() > 0 ||
    await db.outbox.filter((item) => item.detachedFor === userId).count() > 0;
}

export async function hasDetachedWork(userId?: string) {
  const saved = userId ? db.detachedRecords.where("userId").equals(userId) : db.detachedRecords;
  return await saved.count() > 0 || await db.outbox.filter((item) => userId
    ? !item.ownershipUnverified && item.userId === userId
    : !!item.userId || !!item.ownershipUnverified).count() > 0;
}

// Restore the verified account before pushing its pending changes.
export async function restoreDetachedRecords(device: DeviceIdentity) {
  requireLogCacheOwner(device.userId, device.deviceId);
  if (!await waitForLocalData(db.detachedRecords.where("userId").equals(device.userId).count())) return;
  return waitForLocalData(db.transaction("rw", db.detachedRecords, db.titles, db.logs, db.history, db.outbox, async () => {
    const sameDevice = () => requireLogCacheOwner(device.userId, device.deviceId);
    sameDevice();
    const snapshots = await db.detachedRecords.where("userId").equals(device.userId).toArray();
    if (!snapshots.length) return;
    const pending = new Set((await listCurrentOutbox()).map(outboxLogId));
    for (const { logId, draft, history } of snapshots) {
      if (draft && pending.has(logId)) await upsertLogLocal(draft);
      const cached = await db.history.bulkGet(history.map((revision) => revision.id));
      await db.history.bulkPut(history.filter((_, index) => !cached[index]).map((revision): LocalWatchLogHistory => ({
        ...revision, recoveredFor: device.userId,
      })));
    }
    await db.detachedRecords.bulkDelete(snapshots.map(({ userId, logId }) => [userId, logId]));
    sameDevice();
  }));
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
  const userId = getUserId();
  const deviceId = getDeviceId();
  requireLogCacheOwner(userId, deviceId);
  const item: OutboxItem = {
    id: safeUUID(),
    type: "create_log",
    userId: userId ?? undefined,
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
    requireLogCacheOwner(userId, deviceId);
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
  const deviceId = getDeviceId();
  requireLogCacheOwner(userId, deviceId);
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
            !row.ownershipUnverified && (row.userId ?? legacyOwner) === userId && outboxLogId(row) === log.id,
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
        cachedFor: userId ?? undefined,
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
      requireLogCacheOwner(userId, deviceId);
      return saved;
    },
  );
}

export async function transferLocalHistoryOwnership(
  logIds: string[],
  oldUserId: string | undefined,
  userId: string,
) {
  if (!logIds.length) return;
  await db.history.where("logId").anyOf(logIds)
    .filter((revision) => (revision.recoveredFor ?? revision.cachedFor ?? oldUserId) === oldUserId)
    .modify((revision) => {
      revision.cachedFor = userId;
      if (revision.recoveredFor) revision.recoveredFor = userId;
    });
}

async function withPairedTitle(
  item: OutboxItem,
  cached: LocalWatchLog | undefined,
  oldUserId: string,
  legacyOwner: string,
) {
  const body = queuedLogPayload(item);
  const change = body?.log;
  if (
    item.type !== "update_log" || !cached || cached.deletedAt ||
    (cached.cachedFor ?? legacyOwner) !== oldUserId ||
    !cached.titleId || cached.title?.id !== cached.titleId ||
    !change?.payload || change.id !== cached.id || change.op === "delete" ||
    change.payload.titleId != null
  ) return item.payload;

  // A legacy detail edit assumed its log ID still existed. Once pairing merges
  // that ID, the server needs the verified source title to resolve the replay.
  const fields: LogEditChange["payload"] = { ...change.payload, titleId: cached.titleId };
  const hasSourceSpoiler = change.payload.spoiler === undefined &&
    cached.updatedAt === change.updatedAt && typeof cached.spoiler === "boolean";
  if (hasSourceSpoiler) fields.spoiler = cached.spoiler;
  if (hasSourceSpoiler && cached.spoiler) {
    // The old detail screen copied false into its local history even when the
    // edit retained the spoiler flag. Match only the snapshot of this draft.
    const draftSnapshot = historySnapshot(cached);
    const revisions = await db.history.where("recordedAt").equals(change.updatedAt)
      .filter((revision) =>
        revision.logId === cached.id &&
        !revision.cachedFromServer && !revision.spoiler &&
        (revision.recoveredFor ?? revision.cachedFor ?? legacyOwner) === oldUserId &&
        historySnapshot({ ...revision, spoiler: true }) === draftSnapshot,
      )
      .toArray();
    if (revisions.length === 1) await db.history.update(revisions[0].id, { spoiler: true });
  }
  return {
    ...body,
    log: { ...change, payload: fields },
  };
}

/** The pairing API explicitly merges the previous account into the destination. */
export async function transferPairedAccount(
  oldUserId: string | null,
  userId: string,
  checkSource: () => void,
) {
  if (!oldUserId) return;
  await db.transaction("rw", db.outbox, db.logs, db.history, async () => {
    checkSource();
    const legacyOwner =
      localStorage.getItem("watchlog.lastSyncUserId") ?? oldUserId;
    const queue = await db.outbox
      .filter((item) => !item.ownershipUnverified && !item.detachedFor && (item.userId ?? legacyOwner) === oldUserId)
      .toArray();
    const transferred = new Set(queue.map(outboxLogId));
    if (oldUserId !== userId) {
      const byId = new Map((await db.logs.bulkGet([...transferred]))
        .filter((log): log is LocalWatchLog => !!log)
        .map((log) => [log.id, log]));
      await db.outbox.bulkPut(await Promise.all(queue.map(async (item) => ({
        ...item, userId,
        payload: await withPairedTitle(item, byId.get(outboxLogId(item)), oldUserId, legacyOwner),
      }))));
      const active: string[] = [];
      await db.logs.filter((log) =>
        !log.deletedAt && (log.cachedFor === oldUserId || (!log.cachedFor && transferred.has(log.id))),
      ).modify((log) => {
        active.push(log.id);
        log.cachedFor = userId;
      });
      await transferLocalHistoryOwnership(active, oldUserId, userId);
    } else {
      await db.outbox.bulkPut(queue.map((item) => ({ ...item, userId })));
    }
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
    (item) => !item.ownershipUnverified && (item.userId ?? legacyOwner) === userId,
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
