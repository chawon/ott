import assert from "node:assert/strict";
import { chromium } from "playwright";
import { watchlogV30Stores } from "./watchlog-storage-fixture.mjs";

const baseUrl = new URL(process.env.WEB_RUNTIME_URL ?? "http://127.0.0.1:3000");
assert.ok(
  baseUrl.protocol === "http:" &&
    ["127.0.0.1", "localhost", "[::1]"].includes(baseUrl.hostname),
  "Storage verification must use a local server",
);
const profileDirectory = process.env.WEB_STORAGE_PROFILE_DIR;
assert.ok(profileDirectory?.startsWith("/tmp/ott-web-storage-"));
const seed = process.argv.includes("--seed");
const fixtureUrl = new URL("/__watchlog-storage-fixture", baseUrl).href;
const device = {
  "watchlog.userId": "dependency-storage-user",
  "watchlog.deviceId": "dependency-storage-device",
  "watchlog.pairingCode": "TESTCODE",
};
const record = {
  id: "dependency-storage-log",
  titleId: "dependency-storage-title",
  title: {
    id: "dependency-storage-title",
    name: "Dependency storage record",
    type: "movie",
  },
  status: "DONE",
  rating: 4.5,
  note: "Keep this manual note through the library update.",
  origin: "LOG",
  spoiler: false,
  watchedAt: "2026-10-07T10:00:00.000Z",
  createdAt: "2026-10-07T10:00:00.000Z",
  updatedAt: "2026-10-07T10:00:00.000Z",
  syncStatus: "synced",
};
const outbox = {
  id: "dependency-storage-outbox",
  type: "update_log",
  logId: record.id,
  payload: { log: record },
  createdAt: record.createdAt,
  attempts: 0,
};
const legacyRows = {
  titles: { ...record.title, updatedAt: record.updatedAt },
  logs: record,
  history: {
    id: "dependency-storage-history",
    logId: record.id,
    recordedAt: record.updatedAt,
    status: record.status,
    note: record.note,
  },
  outbox,
  bookClassifications: {
    isbn13: "9788936433598",
    status: "RESOLVED",
    source: "DATA4LIBRARY",
    kdcMajor: "8",
    fetchedAt: record.updatedAt,
  },
};

async function seedLegacyDatabase(page) {
  await page.evaluate(async ({ device, rows, stores }) => {
    for (const [key, value] of Object.entries(device)) {
      localStorage.setItem(key, value);
    }
    localStorage.setItem("watchlog.lastSyncAt", rows.logs.updatedAt);
    localStorage.setItem("watchlog.lastSyncUserId", device["watchlog.userId"]);

    await new Promise((resolve, reject) => {
      const request = indexedDB.open("watchlog", 30);
      request.onupgradeneeded = () => {
        for (const [name, keyPath, indexes] of stores) {
          const store = request.result.createObjectStore(name, { keyPath });
          for (const index of indexes) store.createIndex(index, index);
          store.add(rows[name]);
        }
      };
      request.onerror = () => reject(request.error);
      request.onsuccess = () => {
        request.result.close();
        resolve();
      };
    });
  }, { device, rows: legacyRows, stores: watchlogV30Stores });
}

async function verifyUpgrade(page) {
  const errors = [];
  page.on("pageerror", (error) => errors.push(error.message));

  await page.route("**/api/**", (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/sync/push") return route.abort();
    if (path === "/api/logs/page") {
      return route.fulfill({
        json: { items: [], nextCursor: null },
      });
    }
    if (path === "/api/sync/pull") {
      return route.fulfill({
        json: {
          serverTime: record.updatedAt,
          changes: { logs: [], titles: [] },
        },
      });
    }
    return route.fulfill({ json: {} });
  });
  await page.goto(new URL("/en/timeline", baseUrl).href);
  const card = page.getByRole("link", { name: /^Dependency storage record/ });
  await card.waitFor();

  const rowKeys = Object.fromEntries(
    watchlogV30Stores.map(([store, keyPath]) => [store, legacyRows[store][keyPath]]),
  );
  const snapshot = await page.evaluate(
    async ({ rowKeys, deviceKeys }) => {
      const db = await new Promise((resolve, reject) => {
        const request = indexedDB.open("watchlog");
        request.onsuccess = () => resolve(request.result);
        request.onerror = () => reject(request.error);
      });
      try {
        const stores = Array.from(db.objectStoreNames);
        const transaction = db.transaction(stores);
        const detachedKey = stores.includes("detachedRecords")
          ? transaction.objectStore("detachedRecords").keyPath
          : null;
        const entries = await Promise.all(Object.entries(rowKeys).map(([store, key]) =>
          new Promise((resolve, reject) => {
            const request = transaction.objectStore(store).get(key);
            request.onsuccess = () => resolve([store, request.result]);
            request.onerror = () => reject(request.error);
          }),
        ));
        return {
          version: db.version,
          detachedKey,
          rows: Object.fromEntries(entries),
          device: Object.fromEntries(deviceKeys.map((key) => [key, localStorage.getItem(key)])),
        };
      } finally {
        db.close();
      }
    },
    { rowKeys, deviceKeys: Object.keys(device) },
  );
  assert.equal(snapshot.version, 40, "The app upgrades the v30 database to v40");
  assert.deepEqual(snapshot.detachedKey, ["userId", "logId"]);
  assert.deepEqual(snapshot.device, device);
  for (const store of ["titles", "history", "bookClassifications"]) {
    assert.deepEqual(snapshot.rows[store], legacyRows[store], `${store} survived the upgrade`);
  }
  for (const field of ["id", "note", "rating", "watchedAt", "status"]) {
    assert.equal(snapshot.rows.logs[field], record[field]);
    assert.equal(snapshot.rows.outbox.payload.log[field], record[field]);
  }
  for (const field of ["id", "logId", "type", "createdAt"]) {
    assert.equal(snapshot.rows.outbox[field], outbox[field]);
  }

  for (const width of [390, 1280]) {
    await page.setViewportSize({ width, height: 844 });
    assert.ok(await card.isVisible());
    assert.equal(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
      true,
    );
    const box = await card.boundingBox();
    assert.ok(box.width > 100 && box.x >= 0 && box.x + box.width <= width);
    if (process.env.WEB_STORAGE_ARTIFACT_DIR) {
      await page.screenshot({
        path: `${process.env.WEB_STORAGE_ARTIFACT_DIR}/storage-after-${width}.png`,
      });
    }
  }
  await page.context().setOffline(true);
  await page.getByRole("textbox").first().fill("Dependency storage");
  await card.waitFor();
  await page.context().setOffline(false);
  await page.reload();
  await card.waitFor();
  assert.deepEqual(errors, []);
  console.log(
    "PASS: IndexedDB v30 → v40 preserves device, log, history and outbox IDs, manual fields, offline search, reload and responsive layout",
  );
}

const context = await chromium.launchPersistentContext(profileDirectory, {
  headless: true,
  viewport: { width: 390, height: 844 },
  serviceWorkers: "block",
});
try {
  const page = await context.newPage();
  await page.route(fixtureUrl, (route) => route.fulfill({
    contentType: "text/html",
    body: "<title>IndexedDB storage fixture</title>",
  }));
  await page.goto(fixtureUrl);
  const version = await page.evaluate(async () =>
    (await indexedDB.databases()).find(({ name }) => name === "watchlog")?.version,
  );
  if (seed) {
    assert.equal(version, undefined, "Seeding requires a fresh Chromium profile");
    await seedLegacyDatabase(page);
    console.log("PASS: seeded legacy IndexedDB v30 and device in a persistent Chromium profile");
  } else {
    assert.equal(version, 30, "The saved profile must still be v30 before loading the app");
    await verifyUpgrade(page);
  }
} finally {
  await context.close();
}
