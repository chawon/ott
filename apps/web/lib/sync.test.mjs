// Run: node --experimental-vm-modules --test lib/sync.test.mjs
// Execute the actual sync module with isolated API/storage boundaries.
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { stripTypeScriptTypes } from "node:module";
import test from "node:test";
import { createContext, SourceTextModule, SyntheticModule } from "node:vm";
import Dexie from "dexie";
import { IDBCursor, IDBFactory, IDBKeyRange } from "fake-indexeddb";

function deferred() {
  let resolve;
  let reject;
  const promise = new Promise((yes, no) => {
    resolve = yes;
    reject = no;
  });
  return { promise, resolve, reject };
}

async function harness({
  push,
  lookup,
  pull,
  auth,
  pairing,
  otherRequest,
  pathname = "/",
  search = "",
  indexedDB = new IDBFactory(),
} = {}) {
  const events = [];
  const requests = [];
  const pullPaths = [];
  const online = { onLine: true };
  const windowEvents = new EventTarget();
  const storage = new Map([
    ["watchlog.userId", "user"],
    ["watchlog.deviceId", "device"],
    ["watchlog.pairingCode", "PAIRCODE"],
  ]);
  const defaultPull = {
    serverTime: "2026-11-04T00:00:00Z",
    changes: { titles: [], logs: [] },
  };
  const localStorage = {
    getItem: (key) => storage.get(key) ?? null,
    setItem: (key, value) => storage.set(key, value),
    removeItem: (key) => storage.delete(key),
  };
  const context = createContext({
    navigator: online,
    localStorage,
    Headers,
    FormData,
    URLSearchParams,
    AbortController,
    AbortSignal,
    setTimeout,
    clearTimeout,
    Error,
    window: {
      location: { hostname: "localhost", pathname, search, reload: () => events.push("reload") },
      addEventListener: windowEvents.addEventListener.bind(windowEvents),
      removeEventListener: windowEvents.removeEventListener.bind(windowEvents),
      dispatchEvent: (event) => {
        events.push(event.type);
        return windowEvents.dispatchEvent(event);
      },
    },
    CustomEvent,
    console,
    Promise,
    fetch: async (url, init) => {
      const path = url.slice("/api".length);
      if (path === "/auth/pair" && pairing) {
        const result = await pairing(JSON.parse(init.body));
        return result instanceof Response ? result : Response.json(result);
      }
      const user = init.headers.get("X-User-Id");
      const device = init.headers.get("X-Device-Id");
      if (otherRequest && !path.startsWith("/sync/")) {
        return otherRequest(path, { user, device });
      }
      let result;
      if (path.startsWith("/titles/") && lookup) {
        const book = await lookup(path);
        return book instanceof Response ? book : Response.json(book);
      }
      if (path === "/sync/push") {
        const { changes } = JSON.parse(init.body);
        const log = changes.logs[0];
        events.push(`push:${log.id}`);
        requests.push({ path, user, device, log });
        result = (await push?.(log, changes)) ?? { accepted: [log.id], rejected: [] };
      } else {
        events.push("pull");
        requests.push({ path, user, device });
        pullPaths.push(path);
        result = (await pull?.(path)) ?? defaultPull;
      }
      return result instanceof Response ? result : Response.json(result);
    },
  });
  // Exercise production Dexie transactions, IndexedDB serialization and the
  // actual authenticated HTTP error handling against an isolated in-memory DB.
  class TestDatabase extends Dexie {
    constructor(name) {
      super(name, { indexedDB, IDBKeyRange });
    }
  }
  const mocks = {
    dexie: { default: TestDatabase },
    ...(auth ? { "./auth": { ensureAuth: auth } } : {}),
    "./analytics": { trackEvent: async () => {} },
    "./utils": { safeUUID: () => crypto.randomUUID() },
  };
  const modules = new Map();
  async function load(name) {
    if (!modules.has(name)) {
      modules.set(
        name,
        (async () => {
          if (Object.hasOwn(mocks, name)) {
            const exports = mocks[name];
            return new SyntheticModule(
              Object.keys(exports),
              function () {
                for (const [key, value] of Object.entries(exports))
                  this.setExport(key, value);
              },
              { context },
            );
          }
          const file = name.endsWith(".mjs") ? name : `${name}.ts`;
          const source = await readFile(new URL(file, import.meta.url), "utf8");
          return new SourceTextModule(
            stripTypeScriptTypes(source, { mode: "transform" }),
            { context },
          );
        })(),
      );
    }
    return modules.get(name);
  }
  const module = await load("./sync");
  await module.link(load);
  await module.evaluate();
  const { db } = (await load("./db")).namespace;
  const store = (await load("./localStore")).namespace;
  return {
    sync: module.namespace.syncOutbox,
    syncReconnected: module.namespace.syncReconnectedAccount,
    state: module.namespace.getSyncState,
    subscribe: module.namespace.subscribeSyncState,
    idle: module.namespace.IDLE_SYNC_STATE,
    enqueue: (...items) => db.outbox.bulkPut(items),
    queue: () => store.listOutbox(),
    pair: (await load("./auth")).namespace.pairWithCode,
    api: (await load("./api")).namespace.api,
    db,
    store,
    events,
    requests,
    online,
    storage,
    pullPaths,
  };
}

function assertState(h, status, failure = null) {
  assert.deepEqual({ ...h.state() }, { status, failure });
  assert.equal(h.state(), h.state(), "unchanged snapshots must be stable");
}

test("late and concurrent 401 responses only disconnect the device that sent the request", async () => {
  const held = deferred();
  const h = await harness({
    otherRequest: (path) => path === "/auth/held" ? held.promise : new Response(null, { status: 401 }),
    pairing: () => ({ userId: "user", deviceId: "new-device", pairingCode: "PAIRCODE" }),
  });
  const previous = assert.rejects(h.api("/auth/held"), /active device changed/);
  const blocked = await Promise.allSettled([h.api("/auth/devices"), h.api("/auth/profile")]);
  assert.ok(blocked.every(({ status }) => status === "rejected"));
  assert.equal(h.events.filter((event) => event === "auth:revoked").length, 1);
  assert.equal(h.store.getDeviceId(), null);

  await h.pair("PAIRCODE");
  held.resolve(new Response(null, { status: 401 }));
  await previous;
  assert.equal(h.store.getDeviceId(), "new-device");
  await assert.rejects(h.api("/auth/devices"), /revoked/);
  assert.equal(h.store.getDeviceId(), null);
  assert.equal(h.events.filter((event) => event === "auth:revoked").length, 2);
});

test("disconnect hides cached records and retries the owned outbox only after reconnecting", async () => {
  const h = await harness({
    pairing: () => ({ userId: "user", deviceId: "new-device", pairingCode: "PAIRCODE" }),
  });
  const saved = { ...serverRow({ id: "record" }), title };
  await h.store.upsertLogsLocal([saved]);
  await h.enqueue({ ...operation("update_log", "owned-change"), userId: "user" });
  await h.store.disconnectLocalDevice({ userId: "user", deviceId: "device" });
  assert.equal(h.store.getDeviceId(), null);
  assert.equal(await h.store.countLogsLocal(), 0);
  assert.equal((await h.queue())[0].userId, "user");
  assert.equal((await h.store.listCurrentOutbox()).length, 0);
  await h.sync();
  assert.deepEqual(h.requests, []);

  await h.pair("PAIRCODE");
  await h.sync();
  const pushes = h.requests.filter(({ path }) => path === "/sync/push");
  assert.equal(pushes.length, 1);
  assert.equal(pushes[0].device, "new-device");
  assert.equal(pushes[0].log.id, "record");
  assert.equal((await h.queue()).length, 0);
});

test("title lookup limits cursor work to the provider ID and keeps ISBN matching", async (t) => {
  const h = await harness();
  const movie = { type: "movie", provider: "TMDB", name: "Fixture movie" };
  const book = { type: "book", name: "Fixture book" };
  const isbn13 = "9788983921987";
  await h.db.titles.bulkPut([
    ...Array.from({ length: 40 }, (_, index) => ({
      ...movie,
      id: `movie-${index}`,
      providerId: String(800000 + index),
    })),
    { ...movie, id: "movie-primary", providerId: "27205" },
    { ...movie, id: "movie-secondary", providerId: "27205" },
    { ...book, id: "book-id-collision", provider: "GOOGLE_BOOKS", providerId: "27205" },
    { ...book, id: "book-isbn", provider: "NAVER", providerId: isbn13, isbn13 },
  ]);
  const advances = t.mock.method(IDBCursor.prototype, "continue");

  const exact = await h.store.findTitleByProvider("TMDB", "27205");
  assert.equal(exact?.id, "movie-primary");
  assert.ok(advances.mock.callCount() <= 2, "lookup should skip unrelated TMDB titles");

  const edition = await h.store.findTitleByProvider("KAKAO", "27205", { isbn13 });
  assert.equal(edition?.id, "book-isbn");
  const unrelated = await h.store.findTitleByProvider("LOCAL", "27205");
  assert.equal(unrelated, undefined);
});

test("a discussion book keeps its offline bibliography and retries only the original log", async () => {
  let missing = true;
  const h = await harness({
    push: async ({ id }) =>
      missing ? { accepted: [], rejected: [{ id, reason: "title_missing" }] } : undefined,
  });
  const updatedAt = "2026-12-17T00:00:00Z";
  const title = { id: "edition", type: "book", name: "Same title" };
  const cached = {
    ...title, provider: "KAKAO", providerId: "9788983921987",
    isbn13: "9788983921987", author: "Author", publisher: "Original press", updatedAt,
  };
  await h.db.titles.bulkPut([cached, { ...cached, id: "other-edition", author: "Other" }]);
  const log = {
    id: "first", op: "upsert", updatedAt,
    payload: { titleId: title.id, status: "DONE" },
  };
  h.online.onLine = false;
  const saved = await h.store.enqueueCreateLog(
    { id: log.id, title: { ...title, author: undefined }, syncStatus: "pending", updatedAt },
    { logId: log.id, titleId: title.id, log, updatedAt },
  );
  await h.sync();
  assert.deepEqual(h.events, []);
  assert.deepEqual({ ...saved.title }, cached);
  assert.deepEqual(await h.db.titles.get(title.id), cached);
  assert.deepEqual((await h.db.logs.get(log.id)).title, cached);
  h.online.onLine = true;
  await h.sync();
  assertState(h, "failed", "rejected");
  const [queued] = await h.queue();
  assert.equal(queued.payload.title, undefined);
  assert.deepEqual(queued.payload.log, log);
  missing = false;
  await h.sync();
  assert.equal((await h.queue()).length, 0);
  assert.equal(await h.db.logs.count(), 1);
  assert.deepEqual(h.requests.filter((r) => r.log).map((r) => r.log), [log, log]);
});

for (const provider of ["NAVER", "KAKAO", "local-only"]) {
  test(`first book rechecks the ${provider} edition cached after search and freezes the retry`, async () => {
    const localOnly = provider === "local-only";
    const isbn13 = "9788983921987";
    const cached = {
      id: "edition", type: "book", provider: localOnly ? "KAKAO" : provider,
      providerId: isbn13, isbn13, name: "Original book", author: "Author",
      publisher: "Publisher", pubdate: "20200401", overview: "Original synopsis",
      updatedAt: "2026-12-17T00:00:00.123456Z",
    };
    const sent = [];
    let lookups = 0;
    const h = await harness({
      lookup: async (path) => {
        assert.equal(path, "/titles/edition");
        lookups++;
        if (lookups === 1)
          return Response.json({ message: "Other error" }, { status: 400 });
        if (localOnly && !sent.length)
          return Response.json({ error: "BAD_REQUEST", message: "Title not found: edition" }, { status: 400 });
        return cached;
      },
      push: (_log, changes) => {
        sent.push(changes);
        if (sent.length === 1) throw new Error("lost acknowledgement");
      },
    });
    const updatedAt = "2026-12-17T01:00:00Z";
    const selected = { type: "book", name: "Search", provider: "KAKAO", providerId: isbn13, isbn13 };
    await h.db.titles.put(cached);
    const match = await h.store.findTitleByProvider("KAKAO", isbn13, selected);
    const log = { id: "first", op: "upsert", updatedAt, payload: { titleId: match.id, status: "DONE" } };
    h.online.onLine = false;
    await h.store.enqueueCreateLog(
      { id: log.id, title: { ...selected, id: match.id, updatedAt }, updatedAt, syncStatus: "pending" },
      { logId: log.id, titleId: match.id, log, updatedAt, title: { id: match.id, payload: selected } },
    );
    await h.sync();
    assert.equal(lookups, 0);
    assert.deepEqual(await h.db.titles.get(match.id), cached);
    assert.deepEqual((await h.db.logs.get(log.id)).title, cached);
    h.online.onLine = true;
    await h.sync();
    assert.equal(sent.length, 0, "unrelated 400 never authorizes a title write");
    assert.equal((await h.queue()).length, 1);
    await h.sync();
    assert.equal(sent[0].titles.length, Number(localOnly));
    if (localOnly) {
      assert.equal(sent[0].titles[0].payload.author, cached.author);
      assert.equal(sent[0].titles[0].updatedAt, cached.updatedAt);
    }
    assert.deepEqual(sent[0].logs, [log]);
    assert.equal((await h.queue()).length, 1);
    await h.sync();
    assert.equal(lookups, 2);
    assert.deepEqual(sent[1], sent[0]);
    assert.equal((await h.queue()).length, 0);
    assert.equal(await h.db.logs.count(), 1);
  });
}

let sequence = 0;
function item(id) {
  return {
    id,
    type: "update_log",
    logId: id,
    createdAt: new Date(Date.UTC(2026, 10, 1) + sequence++).toISOString(),
    attempts: 0,
    payload: {
      log: {
        id,
        op: "upsert",
        updatedAt: "2026-11-03T18:00:00.000Z",
        payload: { titleId: "canonical-title" },
      },
    },
  };
}

test("a confirmed newer server log settles only its stale operation and unblocks the next push", async () => {
  const h = await harness({
    push: async (log) =>
      log.id === "first"
        ? { accepted: [], rejected: [{ id: log.id, reason: "stale" }] }
        : undefined,
    pull: async () => ({
      serverTime: "2026-11-04T01:00:00Z",
      changes: {
        titles: [],
        logs: [
          {
            createdAt: "2026-11-01T00:00:00Z",
            watchedAt: "2026-11-01T00:00:00Z",
            id: "first",
            titleId: "canonical-title",
            updatedAt: "2026-11-03T23:00:00.000Z",
            status: "DONE",
            note: "edited on another device",
          },
        ],
      },
    }),
  });
  await h.enqueue(item("first"), item("next"));
  await h.sync();
  assert.deepEqual(await h.queue(), []);
  assert.ok(h.events.includes("push:next"));
  assert.equal((await h.db.logs.get("first")).note, "edited on another device");
  assert.equal(h.state(), h.idle);
});

test("overlapping caller waits for queued edit and its pull; requests never overlap", async () => {
  const firstPush = deferred();
  const firstPushStarted = deferred();
  const lastPull = deferred();
  const lastPullStarted = deferred();
  let pullCount = 0;
  const h = await harness({
    push: async ({ id }) => {
      if (id === "first") {
        firstPushStarted.resolve();
        await firstPush.promise;
      }
    },
    pull: async () => {
      if (++pullCount === 2) {
        lastPullStarted.resolve();
        await lastPull.promise;
      }
    },
  });
  assert.equal(h.state(), h.idle);
  const states = [];
  const unsubscribe = h.subscribe(() => states.push({ ...h.state() }));
  await h.enqueue(item("first"));
  const first = h.sync();
  assertState(h, "syncing");
  await firstPushStarted.promise;
  await h.enqueue(item("edit"));
  let joinedDone = false;
  const joined = h.sync().then(() => {
    joinedDone = true;
  });
  await Promise.resolve();
  await Promise.resolve();
  assert.equal(
    joinedDone,
    false,
    "joining caller must not finish while the earlier push is active",
  );
  firstPush.resolve();
  await lastPullStarted.promise;
  assertState(h, "syncing");
  assert.equal(
    joinedDone,
    false,
    "joining caller must wait for the edited record canonical pull",
  );
  lastPull.resolve();
  await Promise.all([first, joined]);
  assert.equal(h.state(), h.idle);
  assert.deepEqual(states, [
    { status: "syncing", failure: null },
    { status: "idle", failure: null },
  ]);
  unsubscribe();
  assert.equal((await h.queue()).length, 0);
  assert.deepEqual(h.events, [
    "push:first",
    "sync:updated",
    "pull",
    "sync:updated",
    "push:edit",
    "sync:updated",
    "pull",
    "sync:updated",
  ]);
  h.online.onLine = false;
  await h.sync();
  assertState(h, "offline");
  assert.equal(states.length, 2, "unsubscribed listeners must not be called");
});

test("failed push retains queue, performs pull, and stops immediate requested rerun", async () => {
  const gate = deferred();
  const started = deferred();
  let rejectOnServer = false;
  const h = await harness({
    push: async (log) => {
      if (rejectOnServer) {
        return { accepted: [], rejected: [{ id: log.id, reason: "stale" }] };
      }
      started.resolve();
      await gate.promise;
      throw new Error("API 503: server unavailable");
    },
  });
  await h.enqueue(item("first"));
  const first = h.sync();
  await started.promise;
  const joined = h.sync();
  gate.resolve();
  await Promise.all([first, joined]);
  assertState(h, "failed", "request");
  assert.equal((await h.queue()).length, 1);
  assert.deepEqual(h.events, ["push:first", "pull", "sync:updated"]);
  rejectOnServer = true;
  await h.sync();
  assertState(h, "failed", "rejected");
  assert.equal((await h.queue()).length, 1);
});

test("offline and auth failures retain work, and later explicit sync can retry", async () => {
  let failAuth = true;
  const h = await harness({
    auth: async () => {
      if (failAuth) throw new Error("auth unavailable");
      return { userId: "user", deviceId: "device" };
    },
  });
  await h.enqueue(item("first"));
  h.online.onLine = false;
  await h.sync();
  assertState(h, "offline");
  assert.deepEqual(h.events, []);
  h.online.onLine = true;
  await h.sync();
  assertState(h, "failed", "auth");
  assert.equal((await h.queue()).length, 1);
  assert.deepEqual(h.events, []);
  failAuth = false;
  await h.sync();
  assert.equal(h.state(), h.idle);
  assert.equal((await h.queue()).length, 0);
});

test("pull failure rejects joined callers and releases the cycle for a later attempt", async () => {
  const started = deferred();
  const gate = deferred();
  let fail = true;
  const h = await harness({
    pull: async () => {
      if (fail) {
        started.resolve();
        await gate.promise;
        throw new Error("pull failed");
      }
    },
  });
  const first = h.sync();
  await started.promise;
  const joined = h.sync();
  gate.resolve();
  const results = await Promise.allSettled([first, joined]);
  assert.deepEqual(
    results.map((item) => item.status),
    ["rejected", "rejected"],
  );
  assertState(h, "failed", "request");
  fail = false;
  await h.sync();
  assert.equal(h.state(), h.idle);
  assert.equal(h.events.filter((event) => event === "pull").length, 2);
});

for (const previousUser of [null, "previous-user"]) {
  test(`paired account hydrates all records instead of using a ${previousUser ? "different account" : "legacy unowned"} checkpoint`, async () => {
    const h = await harness();
    h.storage.set("watchlog.userId", "paired-user");
    h.storage.set("watchlog.lastSyncAt", "2026-11-07T00:00:00Z");
    if (previousUser) h.storage.set("watchlog.lastSyncUserId", previousUser);

    await h.sync();

    assert.deepEqual(h.pullPaths, ["/sync/pull"]);
    assert.equal(h.storage.get("watchlog.lastSyncUserId"), "paired-user");
    assert.equal(h.storage.get("watchlog.lastSyncAt"), "2026-11-04T00:00:00Z");
    assert.equal(h.state(), h.idle);
  });
}

function seedReconciledCheckpoint(h, since) {
  h.storage.set("watchlog.lastSyncAt", since);
  h.storage.set("watchlog.lastSyncUserId", "user");
  h.storage.set(
    h.store.LOG_CACHE_CHECKPOINT_KEY,
    JSON.stringify({ userId: "user", since }),
  );
}

test("a reconciled checkpoint owned by the current account keeps incremental sync", async () => {
  const h = await harness();
  const since = "2026-11-03T12:34:56Z";
  seedReconciledCheckpoint(h, since);
  await h.sync();

  assert.deepEqual(h.pullPaths, [
    `/sync/pull?since=${encodeURIComponent(since)}`,
  ]);
  assert.equal(h.storage.get("watchlog.lastSyncUserId"), "user");
});

test("an old account pull finishing after pairing cannot cache its records or advance the new account checkpoint", async () => {
  const started = deferred();
  const gate = deferred();
  let pullCount = 0;
  const h = await harness({
    pull: async () => {
      const first = ++pullCount === 1;
      if (first) {
        started.resolve();
        await gate.promise;
      }
      return {
        serverTime: first ? "2026-11-07T00:00:00Z" : "2026-11-07T00:01:00Z",
        changes: {
          titles: [],
          logs: [
            {
              id: first ? "old-account-log" : "paired-account-log",
              titleId: "title",
              status: "DONE",
            },
          ],
        },
      };
    },
  });
  const since = "2026-11-03T12:34:56Z";
  seedReconciledCheckpoint(h, since);
  const first = h.sync();
  await started.promise;
  h.storage.set("watchlog.userId", "paired-user");
  const joined = h.sync();
  gate.resolve();
  await Promise.all([first, joined]);

  assert.deepEqual(h.pullPaths, [
    `/sync/pull?since=${encodeURIComponent(since)}`,
    "/sync/pull",
  ]);
  assert.deepEqual(await h.db.logs.toCollection().primaryKeys(), [
    "paired-account-log",
  ]);
  assert.equal(h.storage.get("watchlog.lastSyncUserId"), "paired-user");
  assert.equal(h.storage.get("watchlog.lastSyncAt"), "2026-11-07T00:01:00Z");
});

const sentAt = "2026-11-03T18:00:00.000Z";
const serverAt = "2026-11-03T18:00:00.000456Z";
const title = { id: "canonical-title", name: "Fixture", type: "movie" };
function operation(type, id, recordId = "record", note = "local draft") {
  const row = { ...item(recordId), id, type };
  if (type === "create_log") {
    delete row.logId;
    row.localLogId = recordId;
  }
  row.payload.log.payload = { titleId: title.id, status: "DONE", note };
  return row;
}
function serverRow(overrides = {}) {
  return {
    id: "record",
    titleId: title.id,
    status: "DONE",
    note: "server revision",
    watchedAt: sentAt,
    createdAt: sentAt,
    updatedAt: serverAt,
    ...overrides,
  };
}
function serverPull(logs, titles = [title]) {
  return { serverTime: "2026-11-04T00:00:00Z", changes: { logs, titles } };
}
function stale(log) {
  return { accepted: [], rejected: [{ id: log.id, reason: "stale" }] };
}
function history(id, note = "local draft") {
  return { id, logId: "record", recordedAt: sentAt, status: "DONE", note };
}
async function seed(h, row = operation("update_log", "operation")) {
  const local = {
    ...serverRow(),
    title,
    note: "local draft",
    updatedAt: sentAt,
    syncStatus: "pending",
  };
  await h.store.upsertLogLocal(local);
  await h.store.upsertHistoryLocal([history("existing-history")]);
  await h.enqueue(row);
  return local;
}

async function saveFeelingDraft(h, note, feeling) {
  const local = await h.db.logs.get("record");
  return h.store.saveLogEdit(
    { ...local, note, syncStatus: "pending" },
    { id: local.id, op: "upsert", updatedAt: sentAt, payload: { titleId: title.id, status: "DONE", note } },
    history(note, note),
    feeling,
  );
}

test("a later offline note keeps a queued season switch and its empty episode", async () => {
  const h = await harness();
  const create = operation("create_log", "create");
  const season = {
    replaceSeason: true,
    seasonNumber: 2,
    episodeNumber: null,
    seasonYear: 2026,
    seasonPosterUrl: null,
  };
  Object.assign(create.payload.log.payload, season);
  await seed(h, create);
  await saveFeelingDraft(h, "memo");
  const [queued] = await h.db.outbox.toArray();
  const fields = queued.payload.log.payload;
  assert.equal(fields.note, "memo");
  for (const [key, value] of Object.entries(season)) {
    assert.equal(fields[key], value);
  }
});

test("an untouched edit keeps the raw score locally without updating a peer's feeling", async () => {
  const h = await harness({
    pull: async () => serverPull([serverRow({ rating: null, note: "memo" })]),
  });
  await h.store.upsertLogLocal({ ...serverRow({ rating: 4.5 }), title });
  const saved = await saveFeelingDraft(h, "memo");
  assert.equal(saved.rating, 4.5);
  assert.equal((await h.db.history.get("memo")).rating, 4.5);
  await h.sync();
  const fields = h.requests.find((row) => row.log).log.payload;
  assert.ok(!Object.hasOwn(fields, "rating") && !Object.hasOwn(fields, "clearRating"));
  assert.equal((await h.db.logs.get("record")).rating, null);
});

for (const creating of [false, true]) {
  for (const feeling of [null, 5]) {
    test(`${creating ? "pending create" : "existing record"} keeps an explicit ${feeling === null ? "clear" : "selection"} across a later memo, restart and lost acknowledgement`, async () => {
      const indexedDB = new IDBFactory();
      const before = await harness({ indexedDB });
      before.online.onLine = false;
      if (creating) await seed(before, operation("create_log", "create"));
      await before.store.upsertLogLocal({ ...serverRow({ rating: 4.5, updatedAt: sentAt }), title });
      await saveFeelingDraft(before, "feeling", feeling);
      await saveFeelingDraft(before, "memo");
      assert.equal((await before.db.logs.get("record")).rating, feeling);
      assert.equal((await before.db.history.get("feeling")).rating, feeling);
      assert.equal((await before.db.history.get("memo")).rating, feeling);
      before.db.close();

      let committed = serverRow({ rating: 4.5 });
      let loseResponse = true;
      const after = await harness({
        indexedDB,
        push: (log) => {
          committed = { ...committed, updatedAt: log.updatedAt, note: log.payload.note };
          if (log.payload.clearRating || typeof log.payload.rating === "number") {
            committed.rating = log.payload.rating;
          }
          if (loseResponse) {
            loseResponse = false;
            throw new TypeError("Acknowledgement lost");
          }
        },
        pull: async () => serverPull([committed]),
      });
      const queued = await after.queue();
      const latest = queued.at(-1).payload.log;
      assert.equal(latest.payload.note, "memo");
      assert.equal(latest.payload.rating, feeling);
      assert.equal(latest.payload.clearRating, feeling === null);
      await after.sync();
      assert.equal((await after.queue()).length, queued.length);
      await after.sync();
      assert.equal((await after.queue()).length, 0);
      const pushed = after.requests.flatMap((request) => request.log ? [request.log] : []);
      assert.deepEqual(pushed[0], pushed[1], "retry preserves the original wire operation");
      assert.equal(committed.note, "memo");
      const other = await harness({ pull: async () => serverPull([committed]) });
      await other.sync();
      assert.equal((await other.db.logs.get("record")).rating, feeling);
    });
  }
}

test("a subsequent explicit selection supersedes earlier unsent clears", async () => {
  const h = await harness();
  await h.store.upsertLogLocal({ ...serverRow({ rating: 4.5, updatedAt: sentAt }), title });
  await saveFeelingDraft(h, "clear", null);
  await saveFeelingDraft(h, "memo");
  await saveFeelingDraft(h, "reselect", 3);

  const staged = Array.from(await h.queue(), (row) => row.payload.log);
  assert.deepEqual(staged.map((log) => log.payload.note), ["clear", "memo", "reselect"]);
  assert.ok(staged.slice(0, -1).every(({ payload }) => !Object.hasOwn(payload, "clearRating") && !Object.hasOwn(payload, "rating")));
  assert.equal(staged.at(-1).payload.rating, 3);
  assert.equal(staged.at(-1).payload.clearRating, false);
  assert.equal((await h.db.history.get("clear")).rating, null);
  assert.equal((await h.db.logs.get("record")).rating, 3);
});

test("recovery reads from the rejected change version and accepts sub-millisecond server proof before later create and update", async () => {
  const h = await harness({
    push: async (log) => (log.id === "record" ? stale(log) : undefined),
    pull: async (path) =>
      path.endsWith(encodeURIComponent(sentAt))
        ? serverPull([
            serverRow({ updatedAt: "2026-11-04T03:00:00.000456+09:00" }),
          ])
        : serverPull([]),
  });
  seedReconciledCheckpoint(h, "2026-11-04T00:00:00Z");
  await seed(h);
  await h.enqueue(
    operation("create_log", "create", "next"),
    operation("update_log", "update", "next", "edited"),
  );
  await h.sync();
  assert.deepEqual(
    h.requests.map((req) => req.log?.id ?? req.path),
    [
      "record",
      `/sync/pull?since=${encodeURIComponent(sentAt)}`,
      "next",
      "next",
      "/sync/pull?since=2026-11-04T00%3A00%3A00Z",
    ],
  );
  assert.deepEqual(await h.queue(), []);
  assert.equal((await h.db.logs.get("record")).note, "server revision");
  assert.equal(
    (await h.db.history.get("existing-history")).note,
    "local draft",
  );
});

for (const [name, rows] of [
  ["empty response", []],
  [
    "another canonical record with the same title",
    [serverRow({ id: "different-canonical" })],
  ],
  ["missing version", [serverRow({ updatedAt: undefined })]],
  ["older version", [serverRow({ updatedAt: "2026-11-03T17:59:59.999999Z" })]],
  [
    "the same instant with a different offset",
    [serverRow({ updatedAt: "2026-11-04T03:00:00.000000+09:00" })],
  ],
  ["an incomplete server record", [serverRow({ titleId: undefined })]],
]) {
  test(`stale with ${name} preserves the draft, history and operation while unrelated work proceeds`, async () => {
    const h = await harness({
      push: async (log) => (log.id === "record" ? stale(log) : undefined),
      pull: async () => serverPull(rows),
    });
    await seed(h, operation("create_log", "temp-create"));
    await h.enqueue(
      operation("update_log", "later-same", "record"),
      operation("create_log", "later-other", "other"),
    );
    await h.sync();
    assertState(h, "failed", "rejected");
    assert.deepEqual(
      (await h.queue()).map((row) => row.id),
      ["temp-create", "later-same"],
    );
    assert.deepEqual(
      h.requests.filter((r) => r.log).map((r) => r.log.id),
      ["record", "other"],
    );
    assert.equal((await h.db.logs.get("record")).note, "local draft");
    assert.equal((await h.db.history.get("existing-history")).logId, "record");
  });
}

for (const stage of ["push", "recovery"]) {
  for (const failure of ["401", "503", "network", "offline"]) {
    test(`${stage} ${failure} preserves the account, indexed records, history and retryable operation`, async () => {
      let failed = true;
      function response() {
        if (failure === "offline") h.online.onLine = false;
        if (failure === "offline" || failure === "network")
          throw new TypeError("Failed to fetch");
        return Response.json(
          { message: "fixture failure" },
          { status: Number(failure) },
        );
      }
      const h = await harness({
        push: async (log) =>
          failed && stage === "push" ? response() : stale(log),
        pull: async () =>
          failed && stage === "recovery"
            ? response()
            : serverPull([serverRow()]),
      });
      await seed(h);
      await h.sync();
      assertState(
        h,
        failure === "offline" ? "offline" : "failed",
        failure === "offline" ? null : "request",
      );
      assert.equal((await h.queue())[0].id, "operation");
      assert.equal((await h.db.logs.get("record")).note, "local draft");
      assert.equal(
        (await h.db.history.get("existing-history")).note,
        "local draft",
      );
      assert.equal(h.storage.get("watchlog.userId"), "user");
      assert.equal(h.storage.get("watchlog.deviceId"), "device");
      assert.equal(h.events.includes("auth:revoked"), false);
      assert.equal(h.events.includes("reload"), false);
      failed = false;
      h.online.onLine = true;
      await h.sync();
      assert.equal((await h.queue()).length, 0);
      assert.equal((await h.db.logs.get("record")).note, "server revision");
      assert.equal(h.state(), h.idle);
    });
  }
}

for (const originalType of ["create_log", "update_log"]) {
  test(`a new edit during conflict recovery of ${originalType} survives clock skew and interruption, including its history`, async () => {
    const started = deferred(),
      release = deferred();
    let firstRead = true,
      interrupt = true;
    const h = await harness({
      push: async (log) =>
        log.payload.note === "local draft"
          ? stale(log)
          : interrupt
            ? Response.json({}, { status: 401 })
            : undefined,
      pull: async () => {
        if (firstRead) {
          firstRead = false;
          started.resolve();
          await release.promise;
        }
        return serverPull([serverRow()]);
      },
    });
    const draft = await seed(h, operation(originalType, "sent"));
    const running = h.sync();
    await started.promise;
    const change = {
      id: "record",
      op: "upsert",
      updatedAt: sentAt,
      payload: { titleId: title.id, status: "DONE", note: "just edited" },
    };
    await h.store.saveLogEdit(
      { ...draft, note: "just edited" },
      change,
      history("new-history", "just edited"),
    );
    release.resolve();
    await running;
    assertState(h, "failed", "request");
    const [remaining] = await h.queue();
    assert.equal((await h.queue()).length, 1);
    assert.equal(remaining.id === "sent", originalType === "create_log");
    assert.equal(remaining.payload.log.payload.note, "just edited");
    assert.ok(
      Date.parse(remaining.payload.log.updatedAt) > Date.parse(serverAt),
    );
    assert.equal((await h.db.logs.get("record")).note, "just edited");
    assert.equal(
      (await h.db.history.get("existing-history")).note,
      "local draft",
    );
    assert.equal((await h.db.history.get("new-history")).note, "just edited");
    assert.equal(
      h.requests.filter((r) => r.log?.payload.note === "local draft").length,
      1,
    );
    interrupt = false;
    await h.sync();
    assert.equal((await h.queue()).length, 0);
    assert.equal((await h.db.logs.get("record")).note, "just edited");
  });
}

for (const stage of ["push", "recovery"]) {
  test(`a different account taking over during ${stage} cannot replay or acknowledge the old work`, async () => {
    const started = deferred(),
      release = deferred();
    let first = true;
    async function waitOnce() {
      if (first) {
        first = false;
        started.resolve();
        await release.promise;
      }
    }
    const h = await harness({
      push: async (log) => {
        if (stage === "push") await waitOnce();
        return stale(log);
      },
      pull: async () => {
        if (stage === "recovery") await waitOnce();
        return serverPull([serverRow()]);
      },
    });
    await seed(h);
    const running = h.sync();
    await started.promise;
    h.storage.set("watchlog.userId", "different");
    h.storage.set("watchlog.deviceId", "different-device");
    release.resolve();
    await running;
    await h.sync();
    assert.deepEqual(
      h.requests.filter((r) => r.log).map((r) => r.user),
      ["user"],
    );
    assert.deepEqual(
      (await h.queue()).map((r) => [r.id, r.userId]),
      [["operation", "user"]],
    );
    assert.equal((await h.db.logs.get("record")).note, "local draft");
    assert.equal(
      (await h.db.history.get("existing-history")).note,
      "local draft",
    );
    assert.equal(
      h.requests.some(
        (r) => r.user === "different" && r.device === "different-device",
      ),
      true,
    );
  });
}

test("only a successful explicit account merge resumes the known source outbox in the paired account", async () => {
  let fail = true;
  const h = await harness({
    pairing: async ({ oldUserId }) => {
      assert.equal(oldUserId, "user");
      return fail
        ? Response.json({}, { status: 401 })
        : { userId: "paired", deviceId: "paired-device", pairingCode: "PAIR2" };
    },
  });
  h.storage.set("watchlog.lastSyncUserId", "user");
  await h.enqueue({ ...item("known"), userId: "user" }, item("legacy"), {
    ...item("other"),
    userId: "someone-else",
  });
  await assert.rejects(h.pair("PAIR2"));
  assert.deepEqual(
    (await h.queue()).map((r) => r.userId),
    ["user", undefined, "someone-else"],
  );
  fail = false;
  await h.pair("PAIR2");
  assert.deepEqual(
    (await h.queue()).map((r) => r.userId),
    ["paired", "paired", "someone-else"],
  );
  await h.sync();
  assert.deepEqual(
    h.requests.filter((r) => r.log).map((r) => [r.user, r.log.id]),
    [
      ["paired", "known"],
      ["paired", "legacy"],
    ],
  );
  assert.deepEqual(
    (await h.queue()).map((r) => r.id),
    ["other"],
  );
});

for (const [label, legacy, lostResponse, sourceSpoiler, destinationSpoiler, destinationRating = 4.5] of [
  ["normal response", false, false, true, true],
  ["lost response", false, true, true, true],
  ["legacy detail edit", true, false, true, true],
  ["legacy detail edit after a lost response", true, true, true, true],
  ["legacy detail restores the source spoiler over a newer destination", true, true, true, false],
  ["legacy detail preserves a source without spoilers over a newer destination", true, false, false, true],
  ["memo edit keeps the newer destination rating", false, false, true, false, 3],
  ["memo retry keeps the newer destination rating", false, true, true, false, 3],
]) {
  test(`paired offline edit settles on the server ID (${label})`, async () => {
    const series = { ...title, type: "series" };
    const book = { ...title, id: "other-title", name: "Other book", type: "book" };
    const source = serverRow({
      id: "before-pair",
      spoiler: sourceSpoiler,
      rating: 4.5,
      seasonNumber: 2,
      updatedAt: "2026-11-02T00:00:00Z",
    });
    const bookLog = serverRow({ id: "untouched-book", titleId: book.id, note: "book note" });
    // Sort the representative after the alias to exercise the complete title lookup.
    let canonical = {
      ...source, id: "representative", spoiler: destinationSpoiler, rating: destinationRating,
      updatedAt: sourceSpoiler === destinationSpoiler ? source.updatedAt : "2026-11-03T17:00:00Z",
    };
    let paired = false;
    let pushes = 0;
    let lookups = 0;
    const indexedDB = new IDBFactory();
    const options = {
      indexedDB,
      pairing: ({ oldUserId }) => {
        assert.equal(oldUserId, "user");
        paired = true;
        return { userId: "paired", deviceId: "paired-device", pairingCode: "PAIR2" };
      },
      push: (log) => {
        if (log.payload.titleId !== series.id) {
          return { accepted: [], rejected: [{ id: log.id, reason: "invalid_log_payload" }] };
        }
        if (++pushes === 1) {
          canonical = { ...canonical, ...log.payload, updatedAt: log.updatedAt };
          if (lostResponse) throw new TypeError("The response was lost after commit");
        }
        return { accepted: [log.id], rejected: [] };
      },
      pull: (path) => serverPull(
        path.includes("?") ? [] : [paired ? canonical : source, bookLog],
        path.includes("?") ? [] : [series, book],
      ),
      otherRequest: (path, device) => {
        assert.equal(path, `/logs?titleId=${title.id}&limit=2`);
        assert.deepEqual(device, { user: "paired", device: "paired-device" });
        lookups++;
        return Response.json([{ ...canonical, title: series }]);
      },
    };
    let h = await harness(options);
    const restart = async () => {
      const storage = h.storage;
      h.db.close();
      h = await harness(options);
      for (const [key, value] of storage) h.storage.set(key, value);
    };
    await h.sync();
    const cached = await h.db.logs.get(source.id);
    const sourceHistory = { ...source, id: "source-history", logId: source.id, recordedAt: source.updatedAt };
    await h.store.upsertHistoryLocal([sourceHistory], "user", "device", "server");
    const edit = { note: "offline change", seasonNumber: 4, episodeNumber: 17, status: "DONE" };
    const revision = {
      ...source, ...edit, id: "offline-revision", logId: source.id, recordedAt: sentAt,
      spoiler: legacy ? false : sourceSpoiler,
    };
    const wire = {
      id: source.id, op: "upsert", updatedAt: sentAt,
      payload: { ...edit, ...(legacy ? {} : { titleId: source.titleId, spoiler: sourceSpoiler }) },
    };
    h.online.onLine = false;
    await h.store.saveLogEdit(
      { ...cached, ...edit, updatedAt: sentAt, syncStatus: "pending" },
      wire,
      revision,
    );
    h.online.onLine = true;
    await h.pair("PAIR2");
    assert.equal((await h.queue())[0].payload.log.payload.titleId, series.id);
    const sent = [];
    await h.sync();
    sent.push(...h.requests.filter((request) => request.log));
    if (lostResponse) {
      assertState(h, "failed", "request");
      assert.equal((await h.queue()).length, 1);
      assert.equal((await h.db.logs.get(canonical.id)).note, revision.note);
      await restart();
      await h.sync();
      sent.push(...h.requests.filter((request) => request.log));
      assert.ok(h.pullPaths.every((path) => path.includes("?since=")));
    }
    assert.equal(pushes, lostResponse ? 2 : 1);
    assert.equal(lookups, lostResponse ? 1 : 0);
    if (lostResponse) assert.equal(JSON.stringify(sent[0].log), JSON.stringify(sent[1].log));
    for (const request of sent) {
      assert.equal(request.user, "paired");
      assert.deepEqual(request.log, {
        ...wire,
        payload: { ...wire.payload, titleId: series.id, spoiler: sourceSpoiler },
      });
    }
    assert.deepEqual(await h.queue(), []);
    for (const rows of [
      await h.store.listLogsLocal({}),
      await h.store.listAllLogsLocal(),
    ]) {
      assert.deepEqual(Array.from(rows, ({ id }) => id).sort(), [canonical.id, bookLog.id].sort());
    }
    assert.deepEqual(Array.from(await h.store.listLogsByTitleLocal(series.id, 10), ({ id }) => id), [canonical.id]);
    assert.equal(await h.db.logs.get(source.id), undefined);
    const current = await h.db.logs.get(canonical.id);
    assert.deepEqual([current.note, current.spoiler, current.rating, current.seasonNumber, current.episodeNumber],
      [edit.note, sourceSpoiler, destinationRating, 4, 17]);
    assert.equal((await h.db.logs.get(bookLog.id)).note, bookLog.note);
    const localHistory = await h.db.history.get(revision.id);
    assert.equal(localHistory.logId, canonical.id);
    assert.equal(localHistory.spoiler, sourceSpoiler);
    assert.equal(localHistory.rating, 4.5);
    const remoteHistory = [
      { ...canonical, id: "server-edit", logId: canonical.id, recordedAt: serverAt },
      { ...canonical, id: "destination-history", note: "destination note", logId: canonical.id, recordedAt: source.updatedAt },
      { ...sourceHistory, logId: canonical.id },
    ];
    await h.store.upsertHistoryLocal(remoteHistory, "paired", "paired-device", "server");
    const historyIds = (rows) => Array.from(rows, ({ id }) => id).sort();
    assert.deepEqual(historyIds(await h.store.listHistoryWithRecoveredLocal(canonical.id, remoteHistory, 10)), historyIds(remoteHistory));
    assert.equal((await h.db.history.where("logId").equals(canonical.id).count()), remoteHistory.length + 1);
    await restart();
    h.online.onLine = false;
    assert.deepEqual(historyIds(await h.store.listHistoryLocal(canonical.id, 10)), historyIds(remoteHistory));
    h.online.onLine = true;
    await h.sync();
    assert.equal(await h.db.logs.get(source.id), undefined);
    assert.deepEqual(await h.queue(), []);
    h.db.close();
  });
}

test("pairing leaves other owners and deleted records alone and never guesses a legacy title", async () => {
  const canonical = serverRow({ id: "paired-canonical" });
  const h = await harness({
    pairing: () => ({ userId: "paired", deviceId: "paired-device", pairingCode: "PAIR2" }),
    pull: () => serverPull([canonical]),
  });
  const source = { ...serverRow({ id: "paired-source" }), title, cachedFor: "user", syncStatus: "synced" };
  const foreign = { ...source, id: "foreign", cachedFor: "other" };
  const tombstone = { ...source, id: "deleted", deletedAt: serverAt };
  const foreignHistory = { ...history("foreign-history"), logId: foreign.id, cachedFor: foreign.cachedFor };
  const deletedHistory = { ...history("deleted-history"), logId: tombstone.id, cachedFor: tombstone.cachedFor };
  const foreignEdit = { ...operation("update_log", "foreign-edit", foreign.id), userId: "other" };
  const unproven = { ...operation("update_log", "unproven-edit", "missing-cache"), userId: "user" };
  delete unproven.payload.log.payload.titleId;
  await h.db.logs.bulkPut([source, foreign, tombstone]);
  await h.db.history.bulkPut([foreignHistory, deletedHistory]);
  await h.enqueue(foreignEdit, unproven);
  await h.pair("PAIR2");
  assert.deepEqual(await h.db.outbox.get(foreignEdit.id), foreignEdit);
  assert.deepEqual(await h.db.outbox.get(unproven.id), { ...unproven, userId: "paired" });
  // The historical source has no queued update, but its ownership was verified
  // by the explicit pair and the authoritative pull can replace its cached ID.
  await h.db.outbox.delete(unproven.id);
  await h.sync();
  assert.equal(await h.db.logs.get(source.id), undefined);
  assert.ok(await h.db.logs.get(canonical.id));
  assert.deepEqual(await h.db.logs.get(foreign.id), foreign);
  assert.deepEqual(await h.db.logs.get(tombstone.id), tombstone);
  assert.deepEqual(await h.db.history.get(foreignHistory.id), foreignHistory);
  assert.deepEqual(await h.db.history.get(deletedHistory.id), deletedHistory);
  assert.deepEqual(await h.db.outbox.get(foreignEdit.id), foreignEdit);
  assert.ok(h.requests.every(({ user }) => user === "paired"));
});

test("a newer local edit survives while the accepted alias is waiting for its representative", async () => {
  const entered = deferred(), release = deferred();
  const firstVersion = "2026-11-03T18:00:00.000Z";
  const laterVersion = "2026-11-03T19:00:00.000Z";
  let checks = 0;
  let canonical = serverRow({ id: "representative", note: "first draft", updatedAt: firstVersion });
  const h = await harness({
    push: (log) => {
      canonical = { ...canonical, ...log.payload, updatedAt: log.updatedAt };
      return { accepted: [log.id], rejected: [] };
    },
    pull: () => serverPull([]),
    otherRequest: async (path) => {
      assert.equal(path, `/logs?titleId=${title.id}&limit=2`);
      if (++checks === 1) {
        entered.resolve();
        await release.promise;
      }
      return Response.json([{ ...canonical, title }]);
    },
  });
  const op = { ...operation("update_log", "first", "record", "first draft"), attempts: 1, userId: "user" };
  const local = await seed(h, op);
  await h.store.upsertLogsLocal([{ ...canonical, title }]);
  const running = h.sync();
  await entered.promise;
  const edit = { ...local, note: "later draft", updatedAt: laterVersion };
  const change = {
    id: local.id, op: "upsert", updatedAt: laterVersion,
    payload: { titleId: title.id, status: "DONE", note: edit.note },
  };
  try {
    await h.store.saveLogEdit(edit, change, { ...history("later-history", edit.note), recordedAt: laterVersion });
  } finally {
    release.resolve();
  }
  await running;
  assert.equal((await h.db.logs.get(local.id)).note, edit.note);
  assert.deepEqual((await h.queue()).map((row) => row.payload.log), [change]);
  assert.equal((await h.db.history.get("later-history")).logId, local.id);
  await h.sync();
  assert.equal((await h.db.logs.get(canonical.id)).note, edit.note);
  assert.equal((await h.db.history.get("later-history")).logId, canonical.id);
  assert.equal(await h.db.logs.get(local.id), undefined);
  assert.deepEqual(await h.queue(), []);
});

test("an exact cached history ID cannot consume another recovered edit with the same fields", async () => {
  const h = await harness();
  const fields = { ...history("exact-server", "same content"), watchedAt: sentAt, spoiler: false };
  await h.db.history.bulkPut([
    { ...fields, cachedFor: "user", recoveredFor: "user" },
    { ...fields, id: "already-replayed", recordedAt: serverAt, cachedFor: "user", recoveredFor: "user" },
    { ...fields, id: "local-only", recordedAt: "2026-11-03T17:00:00Z", cachedFor: "user", recoveredFor: "user" },
  ]);
  const server = [fields, { ...fields, id: "new-server", recordedAt: "2026-11-03T19:00:00Z" }];
  await h.store.upsertHistoryLocal(server, "user", "device", "server");
  const ids = (rows) => Array.from(rows, ({ id }) => id);
  const expected = ["new-server", "exact-server", "local-only"];
  assert.deepEqual(ids(await h.store.listHistoryWithRecoveredLocal(fields.logId, server, 10)), expected);
  assert.deepEqual(ids(await h.store.listHistoryLocal(fields.logId, 10)), expected);
  assert.equal(await h.db.history.count(), 4);
});

test("only the acknowledged memo uses the verified remote rating to deduplicate", async () => {
  const h = await harness();
  const fields = { ...history("acknowledged", "same content"), watchedAt: sentAt, spoiler: false, rating: 4.5 };
  await h.db.history.bulkPut([
    { ...fields, cachedFor: "user", recoveredFor: "user",
      acknowledgedEdit: { userId: "user", version: sentAt, serverRating: 3 } },
    { ...fields, id: "unacknowledged", cachedFor: "user", recoveredFor: "user" },
    { ...fields, id: "local-only", rating: 3, recordedAt: "2026-11-03T19:00:00Z",
      cachedFor: "user", recoveredFor: "user" },
  ]);
  const server = [{ ...fields, id: "server-edit", rating: 3, recordedAt: serverAt }];
  await h.store.upsertHistoryLocal(server, "user", "device", "server");
  const ids = (rows) => Array.from(rows, ({ id }) => id).sort();
  const expected = ["local-only", "server-edit", "unacknowledged"];
  assert.deepEqual(ids(await h.store.listHistoryWithRecoveredLocal(fields.logId, server, 10)), expected);
  assert.deepEqual(ids(await h.store.listHistoryLocal(fields.logId, 10)), expected);
  assert.equal((await h.db.history.get("acknowledged")).rating, 4.5);
});

test("an unowned legacy operation with a different known checkpoint owner stays with that account", async () => {
  const h = await harness();
  h.storage.set("watchlog.lastSyncUserId", "previous");
  await h.enqueue(item("legacy"), { ...item("current"), userId: "user" });
  await h.sync();
  assert.deepEqual(
    h.requests.filter((r) => r.log).map((r) => r.log.id),
    ["current"],
  );
  assert.deepEqual(
    (await h.queue()).map((r) => [r.id, r.userId]),
    [["legacy", "previous"]],
  );
});

test("a successful but superseded pairing response cannot transfer messages or replace the active identity", async () => {
  const started = deferred(),
    release = deferred();
  const h = await harness({
    pairing: async () => {
      started.resolve();
      await release.promise;
      return {
        userId: "paired",
        deviceId: "paired-device",
        pairingCode: "PAIR2",
      };
    },
  });
  await h.enqueue({ ...item("source-operation"), userId: "user" });
  const running = h.pair("PAIR2");
  await started.promise;
  h.storage.set("watchlog.userId", "other");
  h.storage.set("watchlog.deviceId", "other-device");
  release.resolve();
  await assert.rejects(running, /active account changed/);
  assert.equal(h.storage.get("watchlog.userId"), "other");
  assert.equal((await h.queue())[0].userId, "user");
});

test("a second pairing during the IndexedDB transfer rolls the transfer back and keeps the latest session", async () => {
  const h = await harness({
    pairing: async () => ({
      userId: "paired",
      deviceId: "paired-device",
      pairingCode: "PAIR2",
    }),
  });
  await h.enqueue({ ...item("source"), userId: "user" });
  h.db.outbox.hook("updating", () => {
    h.storage.set("watchlog.userId", "newer-session");
    h.storage.set("watchlog.deviceId", "newer-device");
  });
  await assert.rejects(h.pair("PAIR2"), /active account changed/);
  assert.equal(h.storage.get("watchlog.userId"), "newer-session");
  assert.equal(h.storage.get("watchlog.deviceId"), "newer-device");
  assert.equal((await h.queue())[0].userId, "user");
});

test("a second tab can save and retry a same-key edit while the first tab's stale read is suspended", async () => {
  const indexedDB = new IDBFactory();
  const started = deferred(),
    release = deferred();
  const first = await harness({
    indexedDB,
    push: stale,
    pull: async () => {
      started.resolve();
      await release.promise;
      return serverPull([serverRow()]);
    },
  });
  const second = await harness({
    indexedDB,
    push: async (log) =>
      Date.parse(log.updatedAt) <= Date.parse(serverAt)
        ? stale(log)
        : undefined,
    pull: async () => serverPull([serverRow()]),
  });
  const local = await seed(first, operation("create_log", "same-row"));
  const waiting = first.sync();
  await started.promise;
  await second.store.saveLogEdit(
    { ...local, note: "second tab" },
    {
      id: "record",
      op: "upsert",
      updatedAt: sentAt,
      payload: { titleId: title.id, status: "DONE", note: "second tab" },
    },
    history("second-tab-history", "second tab"),
  );
  await second.store.upsertLogsLocal([{ ...serverRow(), title }]);
  assert.equal((await second.db.logs.get("record")).note, "second tab");
  await second.sync();
  release.resolve();
  await waiting;
  assert.deepEqual(await first.queue(), []);
  assert.equal((await first.db.logs.get("record")).note, "second tab");
  assert.equal(
    (await first.db.history.get("second-tab-history")).note,
    "second tab",
  );
  const sent = second.requests.filter((r) => r.log).map((r) => r.log);
  assert.equal(sent.length, 2);
  assert.ok(Date.parse(sent[1].updatedAt) > Date.parse(serverAt));
});

test("an independent save joined during an unverified stale read is sent before the caller returns", async () => {
  const started = deferred(),
    release = deferred();
  const h = await harness({
    push: async (log) => (log.id === "record" ? stale(log) : undefined),
    pull: async () => {
      started.resolve();
      await release.promise;
      return serverPull([]);
    },
  });
  await seed(h);
  const first = h.sync();
  await started.promise;
  await h.enqueue(item("late"));
  const joined = h.sync();
  release.resolve();
  await Promise.all([first, joined]);
  assert.deepEqual(
    (await h.queue()).map((r) => r.id),
    ["operation"],
  );
  assert.equal(h.requests.filter((r) => r.log?.id === "late").length, 1);
  assertState(h, "failed", "rejected");
});

const deletionTime = "2020-02-01T00:00:00.000001Z";
const deleted = serverRow({
  id: "z-deleted",
  updatedAt: deletionTime,
  deletedAt: deletionTime,
});
const replacement = serverRow({
  id: "a-restored",
  updatedAt: "2019-01-01T00:00:00Z",
});
const { deletedAt: _deletedAt, ...oldListFields } = deleted;
const oldListRow = { ...oldListFields, title };

for (const [order, logs] of [
  ["deleted first", [deleted, replacement]],
  ["active first", [replacement, deleted]],
]) {
  test(`a legacy owned checkpoint repairs old list pollution and retains both identities (${order})`, async () => {
    const h = await harness({
      pull: (path) => serverPull(path.includes("?") ? [] : logs),
    });
    h.storage.set("watchlog.lastSyncUserId", "user");
    h.storage.set("watchlog.lastSyncAt", "2026-11-03T23:00:00Z");
    await h.store.upsertLogsLocal([oldListRow, { ...replacement, title }]);
    await h.store.upsertHistoryLocal([
      { ...history("deleted-history"), logId: deleted.id },
    ]);

    await h.sync();
    await h.store.upsertLogsLocal([oldListRow]); // A pre-fix list request finishes after the repair.
    await h.sync();
    assert.deepEqual(h.pullPaths, [
      "/sync/pull",
      "/sync/pull?since=2026-11-04T00%3A00%3A00Z",
    ]);
    assert.equal((await h.db.logs.get(deleted.id)).deletedAt, deletionTime);
    assert.equal((await h.db.history.get("deleted-history")).logId, deleted.id);
    assert.deepEqual(
      (await h.store.listLogsLocal({})).map((l) => l.id),
      [replacement.id],
    );
    assert.deepEqual(
      (await h.store.listLogsByTitleLocal(title.id, 1)).map((l) => l.id),
      [replacement.id],
    );
    assert.equal(await h.store.countLogsLocal(), 1);
  });
}

test("a cold account retains tombstones against delayed lists but accepts a strictly newer same-ID sync restore", async () => {
  let rows = [deleted, replacement];
  const h = await harness({ pull: () => serverPull(rows) });
  await h.sync();
  const { deletedAt, ...active } = deleted;
  for (const updatedAt of ["2019-01-01T00:00:00Z", deletedAt]) {
    rows = [{ ...active, updatedAt }];
    await h.sync();
    await h.store.upsertLogsLocal([oldListRow]);
    assert.equal((await h.db.logs.get(deleted.id)).deletedAt, deletedAt);
    assert.ok(await h.db.logs.get(replacement.id));
  }
  const next = "2020-02-01T00:00:00.000002Z";
  rows = [
    { ...active, updatedAt: next },
    { ...replacement, deletedAt: next, updatedAt: next },
  ];
  await h.sync();
  assert.deepEqual(
    (await h.store.listLogsLocal({})).map((l) => l.id),
    [deleted.id],
  );
  assert.equal((await h.db.logs.get(deleted.id)).updatedAt, next);
  assert.equal((await h.db.logs.get(replacement.id)).deletedAt, next);
});

test("a full repair retries after a failed request and shares its completed checkpoint across reloads", async () => {
  const indexedDB = new IDBFactory();
  let fail = true;
  const h = await harness({
    indexedDB,
    pull: () =>
      fail ? new Response(null, { status: 503 }) : serverPull([deleted]),
  });
  h.storage.set("watchlog.lastSyncUserId", "user");
  h.storage.set("watchlog.lastSyncAt", "2026-11-03T23:00:00Z");
  await h.store.upsertLogsLocal([oldListRow]);
  h.online.onLine = false;
  await h.sync();
  assert.deepEqual(h.pullPaths, []);
  h.online.onLine = true;
  await assert.rejects(h.sync());
  assert.equal((await h.store.listLogsLocal({})).length, 1);
  assert.equal(h.storage.get("watchlog.lastSyncAt"), "2026-11-03T23:00:00Z");
  fail = false;
  await h.sync();
  assert.deepEqual(h.pullPaths, ["/sync/pull", "/sync/pull"]);
  const restarted = await harness({ indexedDB });
  for (const [key, value] of h.storage) restarted.storage.set(key, value);
  await restarted.sync();
  assert.deepEqual(restarted.pullPaths, [
    "/sync/pull?since=2026-11-04T00%3A00%3A00Z",
  ]);
  assert.equal(await restarted.store.countLogsLocal(), 0);
});

test("pending edits survive a concurrent repair, same-title deduplication and an older list; a later retry sends the draft", async () => {
  const started = deferred(),
    resume = deferred();
  const h = await harness({
    pull: async (path) => {
      if (path.includes("?")) return serverPull([]);
      started.resolve();
      await resume.promise;
      return serverPull([replacement, deleted]);
    },
  });
  await h.store.upsertLogsLocal([oldListRow]);
  const running = h.sync();
  await started.promise;
  const draft = {
    ...oldListRow,
    note: "unsent edit",
    syncStatus: "pending",
    updatedAt: "2018-01-01T00:00:00Z",
  };
  const change = {
    id: deleted.id,
    op: "upsert",
    updatedAt: draft.updatedAt,
    payload: { titleId: title.id, note: draft.note },
  };
  await h.store.saveLogEdit(draft, change, {
    ...history("draft-history", draft.note),
    logId: draft.id,
  });
  const pendingOnly = { ...draft, id: "other-pending" };
  await h.store.upsertLogLocal(pendingOnly);
  resume.resolve();
  await running;
  await h.store.upsertLogsLocal([
    oldListRow,
    { ...oldListRow, id: pendingOnly.id },
  ]);
  for (const id of [draft.id, pendingOnly.id])
    assert.equal((await h.db.logs.get(id)).note, draft.note);
  assert.equal((await h.db.history.get("draft-history")).logId, draft.id);
  assert.deepEqual(
    (await h.queue()).map((row) => row.payload.log),
    [change],
  );
  await h.sync();
  assert.deepEqual(
    h.requests.flatMap((r) => (r.log ? [r.log] : [])),
    [change],
  );
  assert.deepEqual(await h.queue(), []);
});

test("a late list from the previous account cannot seed the new account after reset", async () => {
  const h = await harness();
  const owner = h.store.getUserId();
  await h.store.resetLocalState();
  h.store.setUserId("next-account");
  await assert.rejects(h.store.upsertLogsLocal([oldListRow], owner));
  assert.equal(await h.db.titles.count(), 0);
  assert.equal(await h.db.logs.count(), 0);
});

test("switching accounts during the legacy repair discards the response and the original owner can retry", async () => {
  const started = deferred(),
    resume = deferred();
  let count = 0;
  const h = await harness({
    pull: async () => {
      if (++count === 1) {
        started.resolve();
        await resume.promise;
      }
      return serverPull(count === 2 ? [] : [deleted]);
    },
  });
  h.storage.set("watchlog.lastSyncUserId", "user");
  h.storage.set("watchlog.lastSyncAt", "2026-11-03T23:00:00Z");
  await h.store.upsertLogsLocal([oldListRow]);
  const running = h.sync();
  await started.promise;
  h.store.setUserId("different");
  h.store.setDeviceId("another-device");
  resume.resolve();
  await running;
  assert.equal((await h.db.logs.get(deleted.id)).deletedAt, undefined);
  h.store.setUserId("user");
  h.store.setDeviceId("device");
  await h.sync();
  assert.deepEqual(
    h.requests.map((r) => [r.user, r.path]),
    [
      ["user", "/sync/pull"],
      ["different", "/sync/pull"],
      ["user", "/sync/pull"],
    ],
  );
  assert.equal((await h.db.logs.get(deleted.id)).deletedAt, deletionTime);
});

test("a stale push before the upgrade pull cannot reassign an old list row's history", async () => {
  const h = await harness({
    push: stale,
    pull: (path) =>
      serverPull(path.includes("?") ? [replacement] : [deleted, replacement]),
  });
  h.storage.set("watchlog.lastSyncUserId", "user");
  h.storage.set("watchlog.lastSyncAt", "2026-11-03T23:00:00Z");
  await h.store.upsertLogsLocal([oldListRow]);
  await h.store.upsertHistoryLocal([
    { ...history("old-list-history"), logId: deleted.id },
  ]);
  const edit = operation("update_log", "old-update", replacement.id);
  edit.payload.log.updatedAt = "2018-06-01T00:00:00Z";
  await h.enqueue(edit);
  await h.sync();
  assert.deepEqual(await h.queue(), []);
  assert.equal((await h.db.logs.get(deleted.id)).deletedAt, deletionTime);
  assert.equal((await h.db.history.get("old-list-history")).logId, deleted.id);
});


test("a detached unsent create restores its intermediate edits only for its original account", async () => {
  let target = "different";
  const h = await harness({
    pairing: (request) => {
      assert.deepEqual(Object.keys(request), ["code"]);
      return { userId: target, deviceId: `${target}-new`, pairingCode: "PAIRCODE" };
    },
  });
  const id = "offline-draft";
  const initial = { ...serverRow({ id, note: "initial" }), title, syncStatus: "pending" };
  const wire = operation("create_log", "fixture-create", id, initial.note).payload.log;
  await h.store.enqueueCreateLog(initial, { logId: id, titleId: title.id, updatedAt: sentAt, log: wire });
  await h.store.upsertHistoryLocal([{ ...history("offline-initial", "initial"), logId: id }]);
  for (const [name, updatedAt] of [["intermediate", "2026-11-03T18:00:01Z"], ["final", "2026-11-03T18:00:02Z"]]) {
    const draft = { ...initial, updatedAt, note: name };
    await h.store.saveLogEdit(draft, {
      ...wire, updatedAt, payload: { ...wire.payload, note: name },
    }, { ...history(`offline-${name}`, name), logId: id, recordedAt: updatedAt });
  }
  assert.equal((await h.queue()).length, 1);
  await h.store.disconnectLocalDevice({ userId: "user", deviceId: "device" });
  assert.equal(await h.db.history.count(), 0);
  assert.equal(await h.db.logs.count(), 0);

  await h.pair("DIFFCODE");
  assert.equal(await h.db.logs.count(), 0);
  assert.equal(await h.db.history.count(), 0);
  await h.sync();
  assert.equal(h.requests.filter(({ path }) => path === "/sync/push").length, 0);
  await h.store.disconnectLocalDevice({ userId: "different", deviceId: "different-new" });

  target = "user";
  await h.pair("PAIRCODE");
  assert.equal((await h.db.logs.get(id)).note, "final");
  assert.deepEqual((await h.store.listHistoryLocal(id, 10)).map(({ note }) => note), ["final", "intermediate", "initial"]);
  await h.sync();
  assert.deepEqual(h.requests.flatMap(({ log }) => log?.payload?.note ?? []), ["final"]);
  const serverHi = { ...history("server-final", "final"), logId: id, recordedAt: "2026-11-03T18:01:00Z" };
  const displayed = await h.store.listHistoryWithRecoveredLocal(id, [serverHi], 10);
  assert.deepEqual(Array.from(displayed, ({ id }) => id), ["server-final", "offline-intermediate", "offline-initial"]);
});

test("guided My space sync sends only the explicitly reconnected owner's updates", async () => {
  const h = await harness({
    pathname: "/en/account",
    search: "?ai_reconnect=1",
    pairing: (request) => {
      assert.deepEqual(Object.keys(request), ["code"]);
      return { userId: "user", deviceId: "replacement", pairingCode: "PAIRCODE" };
    },
  });
  const base = { ...serverRow({ id: "existing", note: "old" }), title, syncStatus: "synced" };
  await h.store.upsertLogsLocal([base]);
  const historyRows = [];
  for (const [index, note] of ["first", "intermediate", "last"].entries()) {
    const updatedAt = `2026-11-03T18:00:0${index + 1}Z`;
    const { log } = operation("update_log", `edit-${note}`, base.id, note).payload;
    const revision = { ...history(`edited-${note}`, note), logId: base.id, recordedAt: updatedAt };
    historyRows.push(revision);
    await h.store.saveLogEdit({ ...base, updatedAt, note }, { ...log, updatedAt }, revision);
  }
  await h.enqueue(
    { ...operation("update_log", "other-owner", "unrelated"), userId: "different" },
    operation("update_log", "unverified-legacy", "unknown-before-disconnect"),
  );
  await h.store.disconnectLocalDevice({ userId: "user", deviceId: "device" });
  assert.equal((await h.queue()).length, 5);
  await h.enqueue(operation("update_log", "unverified-later", "unknown-after-disconnect"));
  const device = await h.pair("PAIRCODE");
  await h.syncReconnected(device);
  assert.equal(h.state(), h.idle);
  const pushes = h.requests.filter(({ path }) => path === "/sync/push");
  assert.deepEqual(pushes.map(({ user, device, log }) => [user, device, log.payload.note]), [
    ["user", "replacement", "first"],
    ["user", "replacement", "intermediate"],
    ["user", "replacement", "last"],
  ]);
  assert.deepEqual((await h.queue()).map(({ id, userId, ownershipUnverified }) => [id, userId, ownershipUnverified]).sort(), [
    ["other-owner", "different", undefined],
    ["unverified-later", undefined, true],
    ["unverified-legacy", undefined, true],
  ]);
  const serverHistory = historyRows.map((row, index) => ({ ...row, id: `server-${index}` }));
  const displayed = await h.store.listHistoryWithRecoveredLocal(base.id, serverHistory, 10);
  assert.equal(displayed.length, 3);
  assert.ok(displayed.every(({ id }) => id.startsWith("server-")));
});

test("a device-only legacy marker stays protected until its original identity can be verified locally", async () => {
  let pairCount = 0;
  const h = await harness({ pairing: () => { pairCount++; } });
  h.storage.delete("watchlog.userId");
  h.storage.set("watchlog.deviceDisconnectPending.v1", "device");
  await assert.rejects(h.store.resumeLocalDeviceDisconnect(), /Could not check/);
  await assert.rejects(h.pair("PAIRCODE"), /Could not check/);
  assert.equal(pairCount, 0);
  assert.equal(h.storage.get("watchlog.deviceDisconnectPending.v1"), "device");
  h.storage.set("watchlog.aiConfirmedBrowser.v1", JSON.stringify({ userId: "user", deviceId: "device" }));
  await h.store.resumeLocalDeviceDisconnect();
  assert.equal(h.storage.has("watchlog.deviceDisconnectPending.v1"), false);
  assert.equal(h.storage.has("watchlog.deviceId"), false);
});


for (const knownOwner of [false, true]) {
  test(`a ${knownOwner ? "verified" : "unverified"} legacy row alongside newer edits does not stall disconnect`, async () => {
    const h = await harness({ pairing: () => ({ userId: "user", deviceId: "next", pairingCode: "PAIRCODE" }) });
    if (knownOwner) h.storage.set("watchlog.lastSyncUserId", "user");
    const base = { ...serverRow({ id: "legacy-log" }), title, syncStatus: "synced" };
    await h.store.upsertLogsLocal([base]);
    await h.enqueue(operation("update_log", "legacy-unowned", base.id, "legacy draft"));
    for (const note of ["known first", "known second"]) {
      const { log } = operation("update_log", "operation", base.id, note).payload;
      await h.store.saveLogEdit({ ...base, note }, log, { ...history(note, note), logId: base.id });
    }
    await h.store.disconnectLocalDevice({ userId: "user", deviceId: "device" });
    assert.equal(h.storage.has("watchlog.deviceDisconnectPending.v1"), false);
    const legacy = (await h.queue()).find(({ id }) => id === "legacy-unowned");
    assert.equal(legacy.userId, knownOwner ? "user" : undefined);
    assert.equal(legacy.ownershipUnverified, knownOwner ? undefined : true);
    await h.pair("PAIRCODE");
    assert.equal((await h.db.logs.get(base.id)).note, "known second");
    assert.equal((await h.store.listHistoryLocal(base.id, 10)).length, 2);
    await h.sync();
    assert.deepEqual(h.requests.flatMap(({ log }) => log?.payload?.note ?? []),
      [...(knownOwner ? ["legacy draft"] : []), "known first", "known second"]);
    assert.deepEqual((await h.queue()).map(({ id }) => id), knownOwner ? [] : ["legacy-unowned"]);
  });
}
