import { currentAiFirstRecordScope } from "./ai/firstRecordScope";
import { ApiError, apiForSync, ensureAuthIds } from "./api";
import { normalizeBookIsbn13 } from "./bookshelf";
import { db, type LocalWatchLog, type OutboxItem } from "./db";
import { waitForLocalData } from "./localDataDeadline";
import { compareRecordVersions } from "./recordDate";
import {
  findTitleByProvider,
  getTitleLocal,
  getUserId,
  hasDetachedWork,
  isCurrentDevice,
  isDeviceDisconnectPending,
  LOG_CACHE_CHECKPOINT_KEY,
  listOutbox,
  mergeLocalLogAliases,
  outboxLogId as logId,
  recordOutboxError,
  remapLogsForTitle,
  removeLogsByTitleExcept,
  removeTitleLocal,
  restoreDetachedRecords,
  resumeLocalDeviceDisconnect,
  setLogSyncStatus,
  transferLocalHistoryOwnership,
  upsertLogLocal,
  upsertTitleLocal,
} from "./localStore";
import type { Title, WatchLog } from "./types";

let syncPromise: Promise<void> | null = null;
let syncRequested = false;

export type SyncState = Readonly<{
  status: "idle" | "syncing" | "offline" | "failed";
  failure: null | "auth" | "request" | "rejected";
}>;

export const IDLE_SYNC_STATE: SyncState = Object.freeze({
  status: "idle",
  failure: null,
});

let syncState: SyncState = IDLE_SYNC_STATE;
const syncListeners = new Set<() => void>();

export function getSyncState(): SyncState {
  return syncState;
}

export function subscribeSyncState(listener: () => void): () => void {
  syncListeners.add(listener);
  return () => {
    syncListeners.delete(listener);
  };
}

function setSyncState(next: SyncState) {
  if (syncState.status === next.status && syncState.failure === next.failure)
    return;
  syncState = next.status === "idle" ? IDLE_SYNC_STATE : Object.freeze(next);
  for (const listener of syncListeners) {
    try {
      listener();
    } catch (error) {
      // Observers must not interrupt storage or network work.
      console.error("[Sync] State listener failed:", error);
    }
  }
}

class SyncRejectedError extends Error {
  constructor() {
    super("Sync rejected");
  }
}

let recordRevision = 0;

export function getSyncRecordRevision() {
  return recordRevision;
}

function emitSyncUpdate(recordsChanged = true) {
  if (typeof window === "undefined") return;
  if (recordsChanged) recordRevision++;
  window.dispatchEvent(new CustomEvent("sync:updated", { detail: { recordsChanged } }));
}

function getLastSyncAt(userId: string) {
  if (
    typeof localStorage === "undefined" ||
    localStorage.getItem("watchlog.lastSyncUserId") !== userId
  )
    return null;
  // Older clients could discard tombstones after their cursor had passed them.
  // Only a checkpoint produced by this cache format can resume incrementally.
  try {
    const checkpoint = JSON.parse(
      localStorage.getItem(LOG_CACHE_CHECKPOINT_KEY) ?? "null",
    );
    return checkpoint?.userId === userId && typeof checkpoint.since === "string"
      ? checkpoint.since
      : null;
  } catch {
    return null;
  }
}

export function hasSyncedLogCache(userId: string) {
  return getLastSyncAt(userId) !== null;
}

function setLastSyncAt(userId: string, value: string) {
  if (typeof localStorage === "undefined" || getUserId() !== userId) return;
  localStorage.setItem("watchlog.lastSyncAt", value);
  localStorage.setItem("watchlog.lastSyncUserId", userId);
  localStorage.setItem(
    LOG_CACHE_CHECKPOINT_KEY,
    JSON.stringify({ userId, since: value }),
  );
}

type SyncIdentity = { userId: string; deviceId: string };
type PulledLog = Omit<WatchLog, "title"> & { titleId: string };
type PullResponse = {
  serverTime: string;
  changes: { logs: PulledLog[]; titles: Title[] };
};
type OutboxPayload = {
  log?: { id: string; op?: string; updatedAt?: string; payload?: Record<string, unknown> };
  title?: { id: string; payload: Omit<Title, "id"> };
  verifyBook?: boolean;
  updatedAt?: string;
};

class AccountChanged extends Error {}

function requireAccount(auth: SyncIdentity) {
  if (!isCurrentDevice(auth) || isDeviceDisconnectPending())
    throw new AccountChanged();
}

// Account switches during a Dexie await must roll back the entire local commit.
function accountTransaction<T>(auth: SyncIdentity, work: () => Promise<T>) {
  return db.transaction(
    "rw",
    db.titles,
    db.logs,
    db.history,
    db.outbox,
    async () => {
      requireAccount(auth);
      const result = await work();
      requireAccount(auth);
      return result;
    },
  );
}

function payload(item: OutboxItem) {
  return (item.payload ?? {}) as OutboxPayload;
}

function sameOperation(current: OutboxItem, sent: OutboxItem) {
  // Edits may replace a queued create in place, even within the same millisecond.
  return (
    current.id === sent.id &&
    current.type === sent.type &&
    logId(current) === logId(sent) &&
    current.userId === sent.userId &&
    JSON.stringify(current.payload) === JSON.stringify(sent.payload)
  );
}

function newerVersion(candidate?: string, previous?: string) {
  return (compareRecordVersions(candidate, previous) ?? 0) > 0;
}

function isOffline() {
  return typeof navigator !== "undefined" && !navigator.onLine;
}

// Search may predate a pull, and an older installation can have local-only
// titles. Verify only those ambiguous IDs. A failed lookup leaves the operation
// intact. Freeze the decision before the first push so a lost response can
// retry the identical operation even after the new title exists remotely.
async function resolveCachedBook(item: OutboxItem, auth: SyncIdentity) {
  const pending = payload(item);
  if (!pending.verifyBook) return true;
  const { title } = pending;
  if (!title || title.payload.type !== "book") throw new SyncRejectedError();
  const next = { ...pending };
  delete next.verifyBook;
  try {
    const remote = await apiForSync<Title>(
      `/titles/${encodeURIComponent(title.id)}`,
      auth,
    );
    const book = title.payload;
    const isbn = normalizeBookIsbn13(book);
    if (
      !remote ||
      remote.id !== title.id ||
      remote.type !== "book" ||
      !(
        (book.providerId &&
          remote.provider === book.provider &&
          remote.providerId === book.providerId) ||
        (isbn && isbn === normalizeBookIsbn13(remote))
      )
    )
      throw new SyncRejectedError();
    delete next.title;
  } catch (error) {
    if (
      !(
        error instanceof ApiError &&
        error.status === 400 &&
        error.message === `API 400: Title not found: ${title.id}`
      )
    )
      throw error;
  }
  const committed = await accountTransaction(auth, async () => {
    const current = await db.outbox.get(item.id);
    if (!current || !sameOperation(current, item)) return false;
    await db.outbox.update(item.id, { payload: next });
    return true;
  });
  if (committed) item.payload = next;
  return committed;
}

async function pushItem(item: OutboxItem, auth: SyncIdentity) {
  requireAccount(auth);
  const { log, title } = payload(item);
  if (!log || log.id !== logId(item)) throw new SyncRejectedError();
  const res = await apiForSync<{
    accepted: string[];
    rejected: { id: string; reason: string }[];
  }>("/sync/push", auth, {
    method: "POST",
    body: JSON.stringify({
      userId: auth.userId,
      deviceId: auth.deviceId,
      clientTime: new Date().toISOString(),
      changes: { logs: [log], titles: title ? [title] : [] },
    }),
  });
  requireAccount(auth);
  const rejection = res.rejected?.find((row) => row.id === log.id);
  if (rejection?.reason === "stale") return "stale";
  if (rejection || !res.accepted?.includes(log.id))
    throw new SyncRejectedError();
  return "accepted";
}

function fetchChanges(auth: SyncIdentity, since: string | null) {
  requireAccount(auth);
  const query = since ? `?since=${encodeURIComponent(since)}` : "";
  return apiForSync<PullResponse>(`/sync/pull${query}`, auth);
}

async function cacheLog(
  row: PulledLog,
  titles: Map<string, Title>,
  pendingIds: Set<string>,
  verifiedConflict = false,
) {
  if (pendingIds.has(row.id)) return;
  const existing = await db.logs.get(row.id);
  if (!verifiedConflict && existing?.syncStatus === "pending") return;
  if (
    existing?.syncStatus === "synced" &&
    newerVersion(existing.updatedAt, row.updatedAt)
  )
    return;
  // Lists omit deletedAt. Only a strictly newer sync change can restore this ID.
  if (
    existing?.deletedAt &&
    !row.deletedAt &&
    !newerVersion(row.updatedAt, existing.deletedAt)
  )
    return;
  const { titleId, ...fields } = row;
  const title =
    titles.get(titleId) ??
    (await getTitleLocal(titleId)) ??
    ({ id: titleId, type: "movie", name: "Unknown" } as Title);
  const log: WatchLog = {
    ...fields,
    title,
    origin: row.origin ?? "LOG",
    syncStatus: "synced",
  };
  // A targeted conflict read proves this ID only. The account pull can
  // reconcile siblings after it has applied their tombstones.
  if (!row.deletedAt && !verifiedConflict)
    await removeLogsByTitleExcept(titleId, row, pendingIds);
  if (verifiedConflict || row.deletedAt || existing?.deletedAt) {
    // Old installations may have bumped updatedAt just for a failed badge.
    // The checked wire operation supplies the version; keep local history intact.
    const updatedAt = row.updatedAt ?? row.deletedAt;
    if (!updatedAt) return;
    await upsertTitleLocal(title);
    await db.logs.put({ ...log, titleId, updatedAt, cachedFor: getUserId() ?? undefined });
  } else {
    await upsertLogLocal(log);
  }
}

async function pullChanges(auth: SyncIdentity) {
  const res = await fetchChanges(auth, getLastSyncAt(auth.userId));
  await accountTransaction(auth, async () => {
    const pending = new Set((await listOutbox()).map(logId));
    const titles = new Map<string, Title>();
    for (const title of res.changes.titles) {
      titles.set(title.id, title);
      if (title.provider && title.providerId) {
        const local = await findTitleByProvider(
          title.provider,
          title.providerId,
          title,
        );
        if (local && local.id !== title.id) {
          if (await remapLogsForTitle(local.id, title, pending))
            await removeTitleLocal(local.id);
        }
      }
      await upsertTitleLocal(title);
    }
    // A deleted server ID keeps its own history. Mark it before an active
    // sibling can be mistaken for a temporary local ID to merge.
    for (const log of res.changes.logs) {
      if (log.deletedAt) await cacheLog(log, titles, pending);
    }
    for (const log of res.changes.logs) {
      if (!log.deletedAt) await cacheLog(log, titles, pending);
    }
  });
  requireAccount(auth);
  if (res.serverTime) setLastSyncAt(auth.userId, res.serverTime);
  return res.changes.logs.length > 0 || res.changes.titles.length > 0;
}

async function readAcceptedRepresentative(auth: SyncIdentity, sent: OutboxItem) {
  const change = payload(sent).log;
  if (sent.type === "delete_log" || change?.op === "delete") return;
  const local = await db.logs.get(logId(sent));
  if (!local || local.deletedAt || newerVersion(local.updatedAt, change?.updatedAt)) return;
  const sibling = await db.logs.where("titleId").equals(local.titleId)
    .filter((log) => log.id !== local.id && log.cachedFor === auth.userId && !log.deletedAt)
    .first();
  if (!sibling) return;

  // A lost acknowledgement can advance the pull cursor past the representative.
  // An identical replay acknowledges the wire ID without publishing another change.
  requireAccount(auth);
  const query = new URLSearchParams({ titleId: local.titleId, limit: "2" });
  const records = await apiForSync<WatchLog[]>(`/logs?${query}`, auth);
  const representative = records?.length === 1 ? records[0] : undefined;
  const version = compareRecordVersions(representative?.updatedAt, change?.updatedAt);
  if (
    representative && representative.id !== local.id &&
    representative.title?.id === local.titleId && !representative.deletedAt &&
    version !== null && version >= 0
  ) return representative;
}

async function rememberAcceptedHistory(auth: SyncIdentity, sent: OutboxItem, local: LocalWatchLog) {
  const change = payload(sent).log;
  const fields = change?.payload;
  const version = change?.updatedAt;
  if (
    !fields || !version || fields.titleId !== local.titleId ||
    fields.rating != null || fields.clearRating === true || change.op === "delete"
  ) return;

  const editedFields = [
    "status", "note", "spoiler", "ott", "seasonNumber", "episodeNumber", "seasonYear",
    "seasonPosterUrl", "origin", "watchedAt", "place", "occasion",
  ] as const;
  const drafts = await db.history.where("recordedAt").equals(version).filter((revision) => {
    const owner = revision.recoveredFor ?? revision.cachedFor ?? local.cachedFor;
    return revision.logId === local.id && !revision.cachedFromServer &&
      (owner === auth.userId || owner === local.cachedFor) &&
      editedFields.every((field) =>
        !Object.hasOwn(fields, field) || (fields[field] ?? null) === (revision[field] ?? null),
      );
  }).toArray();
  if (drafts.length === 1) {
    await db.history.update(drafts[0].id, { acknowledgedEdit: { userId: auth.userId, version } });
  }
}

async function finishAccepted(auth: SyncIdentity, sent: OutboxItem) {
  const representative = await readAcceptedRepresentative(auth, sent);
  await accountTransaction(auth, async () => {
    const current = await db.outbox.get(sent.id);
    if (!current) return;
    if (!sameOperation(current, sent)) {
      syncRequested = true;
      return;
    }
    await db.outbox.delete(sent.id);
    const id = logId(sent);
    const local = await db.logs.get(id);
    if (!local) return;
    await rememberAcceptedHistory(auth, sent, local);
    if (await db.outbox.filter((row) => logId(row) === id).first()) return;
    if (newerVersion(local.updatedAt, payload(sent).log?.updatedAt)) return;
    if (local.deletedAt) {
      await setLogSyncStatus(id, "synced");
      return;
    }
    if (representative?.title.id === local.titleId) {
      const cached = await db.logs.get(representative.id);
      if (cached?.cachedFor === auth.userId && cached.titleId === local.titleId && !cached.deletedAt) {
        if (
          cached.syncStatus !== "pending" &&
          !newerVersion(cached.updatedAt, representative.updatedAt) &&
          !(await db.outbox.filter((row) => logId(row) === cached.id).first())
        ) {
          await upsertLogLocal({ ...representative, syncStatus: "synced" });
        }
        await mergeLocalLogAliases([local], representative, auth.userId);
        return;
      }
    }
    await db.logs.update(id, { cachedFor: auth.userId, syncStatus: "synced" });
    if (local.cachedFor !== auth.userId) {
      await transferLocalHistoryOwnership([id], local.cachedFor, auth.userId);
    }
  });
}

async function reconcileStale(
  auth: SyncIdentity,
  sent: OutboxItem,
  snapshot: Map<string, OutboxItem>,
) {
  const version = payload(sent).log?.updatedAt;
  if (!version || compareRecordVersions(version, version) === null)
    return false;
  // A regular checkpoint may already be beyond this change. Ask from the
  // rejected wire version so the account's strictly newer row is eligible.
  const res = await fetchChanges(auth, version);
  requireAccount(auth);
  if (isOffline()) throw new Error("Offline during conflict recovery");
  const server = res.changes.logs.find((row) => row.id === logId(sent));
  if (
    !server?.updatedAt ||
    !server.titleId ||
    !server.createdAt ||
    !server.watchedAt ||
    !server.status ||
    !newerVersion(server.updatedAt, version)
  )
    return false;
  const serverVersion = server.updatedAt;
  await accountTransaction(auth, async () => {
    const current = await db.outbox.get(sent.id);
    if (
      !current ||
      current.userId !== auth.userId ||
      logId(current) !== logId(sent)
    )
      return;
    if (sameOperation(current, sent) && current.phase !== "followup")
      await db.outbox.delete(sent.id);
    const pending = await listOutbox();
    const sameLog = pending.filter((row) => logId(row) === server.id);
    if (sameLog.length) {
      // Preserve edits saved while waiting, including an in-place create edit.
      // A skewed device clock may need a successor to the observed server version.
      let floor = serverVersion;
      let rebased = false;
      for (const edit of sameLog) {
        const prior = snapshot.get(edit.id);
        const change = payload(edit).log;
        if (
          edit.userId !== auth.userId ||
          !change?.updatedAt ||
          change.id !== server.id
        )
          continue;
        if (prior && sameOperation(prior, edit) && edit.phase !== "followup") {
          if (newerVersion(change.updatedAt, floor)) floor = change.updatedAt;
          continue;
        }
        if (!newerVersion(change.updatedAt, floor)) {
          const updatedAt = new Date(Date.parse(floor) + 1).toISOString();
          const next = { ...payload(edit), log: { ...change, updatedAt } };
          if (edit.type === "create_log") next.updatedAt = updatedAt;
          await db.outbox.update(edit.id, { payload: next, phase: undefined });
          floor = updatedAt;
          rebased = true;
        } else {
          floor = change.updatedAt;
          await db.outbox.update(edit.id, { phase: undefined });
        }
        syncRequested = true;
      }
      if (rebased) await db.logs.update(server.id, { updatedAt: floor });
      return;
    }
    const titles = new Map(
      res.changes.titles.map((title) => [title.id, title]),
    );
    await cacheLog(server, titles, new Set(pending.map(logId)), true);
  });
  return true;
}

async function markAttemptFailed(
  auth: SyncIdentity,
  sent: OutboxItem,
  message: string,
) {
  await accountTransaction(auth, async () => {
    const current = await db.outbox.get(sent.id);
    if (!current || !sameOperation(current, sent)) return;
    if (current.phase === "sending")
      await db.outbox.update(sent.id, { phase: undefined });
    await recordOutboxError(sent.id, message);
    if (
      !(await db.outbox
        .filter((row) => row.id !== sent.id && logId(row) === logId(sent))
        .first())
    )
      await setLogSyncStatus(logId(sent), "failed");
  });
}

async function syncAccount(auth: SyncIdentity, ownedOnly = false): Promise<SyncState> {
  await restoreDetachedRecords(auth);
  const items = await accountTransaction(auth, async () => {
    const rows = await listOutbox();
    for (const row of rows) {
      if (row.userId || row.ownershipUnverified) continue;
      if (ownedOnly) {
        // A reconnected account does not establish ownership of older local rows.
        await db.outbox.update(row.id, { ownershipUnverified: true });
      } else {
        row.userId = localStorage.getItem("watchlog.lastSyncUserId") ?? auth.userId;
        await db.outbox.update(row.id, { userId: row.userId });
      }
    }
    return rows.filter((row) => !row.ownershipUnverified && row.userId === auth.userId);

  });
  const snapshot = new Map(items.map((item) => [item.id, item]));
  const unverified = new Set<string>();
  let failure: SyncState["failure"] = null;
  for (const queued of items) {
    if (unverified.has(logId(queued))) continue;
    const item = await accountTransaction(auth, async () => {
      const row = await db.outbox.get(queued.id);
      if (!row || row.ownershipUnverified || row.userId !== auth.userId) return;
      // Another tab can save an edit before the push or its conflict read returns.
      if (!row.phase) await db.outbox.update(row.id, { phase: "sending" });
      return row;
    });
    if (!item) continue;
    let checkingStale = false;
    try {
      if (!(await resolveCachedBook(item, auth))) {
        syncRequested = true;
        continue;
      }
      const result = await pushItem(item, auth);
      if (result === "stale") {
        checkingStale = true;
        if (!(await reconcileStale(auth, item, snapshot))) {
          unverified.add(logId(item));
          throw new SyncRejectedError();
        }
      } else {
        await finishAccepted(auth, item);
      }
      emitSyncUpdate();
    } catch (error) {
      if (error instanceof AccountChanged) throw error;
      requireAccount(auth);
      if (isOffline()) return { status: "offline", failure: null };
      await markAttemptFailed(
        auth,
        item,
        error instanceof Error ? error.message : "Sync failed",
      );
      if (error instanceof SyncRejectedError) {
        failure = "rejected";
        if (unverified.has(logId(item))) continue;
      } else {
        failure = "request";
        if (
          checkingStale ||
          (error instanceof ApiError && error.status === 401)
        )
          return { status: "failed", failure };
      }
      break;
    }
  }
  emitSyncUpdate(await pullChanges(auth));
  return failure ? { status: "failed", failure } : IDLE_SYNC_STATE;
}

async function runSyncCycle(): Promise<SyncState> {
  await resumeLocalDeviceDisconnect();
  if (isOffline()) return { status: "offline", failure: null };
  if (!getUserId() && await waitForLocalData(hasDetachedWork())) return IDLE_SYNC_STATE;
  if (!getUserId() && !(await waitForLocalData(db.outbox.filter((item) => !item.userId).count())))
    return IDLE_SYNC_STATE;

  let auth: Awaited<ReturnType<typeof ensureAuthIds>>;
  try {
    auth = await ensureAuthIds({ register: true });
  } catch {
    return { status: "failed", failure: "auth" };
  }
  if (!auth.userId || !auth.deviceId)
    return { status: "failed", failure: "auth" };
  const device = { userId: auth.userId, deviceId: auth.deviceId };
  try {
    return await syncAccount(device);
  } catch (error) {
    if (
      !(error instanceof AccountChanged) &&
      isCurrentDevice(device) &&
      !isDeviceDisconnectPending()
    )
      throw error;
    syncRequested = true;
    return IDLE_SYNC_STATE;
  }
}

export function syncOutbox(): Promise<void> {
  return queueSync(runSyncCycle);
}

// An explicit code connection in the guided My space can sync only the
// device returned by that request. Never enter the normal registration path.
export async function syncReconnectedAccount(device: SyncIdentity) {
  if (currentAiFirstRecordScope() !== "account") throw new AccountChanged();
  while (syncPromise) await syncPromise.catch(() => {});
  requireAccount(device);
  return queueSync(async () => {
    if (currentAiFirstRecordScope() !== "account") return IDLE_SYNC_STATE;
    requireAccount(device);
    if (isOffline()) return { status: "offline", failure: null };
    return syncAccount(device, true);
  });
}

function queueSync(run: () => Promise<SyncState>): Promise<void> {
  syncRequested = true;
  if (syncPromise) return syncPromise;

  syncPromise = (async () => {
    let outcome = IDLE_SYNC_STATE;
    try {
      do {
        syncRequested = false;
        // A concurrent caller may have queued work after this cycle's snapshot.
        // Keep every caller waiting through that work and its canonical pull.
        outcome = await run();
        if (outcome.status !== "idle" && outcome.failure !== "rejected") break;
      } while (syncRequested);
    } catch (error) {
      outcome = { status: "failed", failure: "request" };
      throw error;
    } finally {
      // Failed/offline work remains queued for the next explicit sync request.
      syncPromise = null;
      syncRequested = false;
      setSyncState(outcome);
    }
  })();
  // Assign the shared promise before notifying subscribers that work has begun.
  setSyncState({ status: "syncing", failure: null });
  return syncPromise;
}
