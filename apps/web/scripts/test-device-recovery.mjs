import assert from "node:assert/strict";
import { chromium } from "playwright";

const origin = new URL(process.env.WEB_RUNTIME_URL ?? "http://127.0.0.1:3000");
assert.ok(origin.protocol === "http:" && ["127.0.0.1", "localhost", "[::1]"].includes(origin.hostname));

const helperPath = "/__device-recovery-fixture";
const previous = {
  userId: "00000000-0000-4000-8000-000000000100",
  deviceId: "00000000-0000-4000-8000-000000000101",
};
const current = {
  userId: "00000000-0000-4000-8000-000000000200",
  deviceId: "00000000-0000-4000-8000-000000000201",
};
const marker = "watchlog.deviceDisconnectPending.v1";
const journal = "watchlog.deviceDisconnectContext.v1";
const state = {
  "watchlog.userId": previous.userId,
  "watchlog.deviceId": previous.deviceId,
  "watchlog.pairingCode": "FIXTURE2",
  "watchlog.aiConfirmedBrowser.v1": JSON.stringify(previous),
  [marker]: previous.deviceId,
};

const browser = await chromium.launch();

async function fixture(locale) {
  const context = await browser.newContext({
    locale: locale === "ko" ? "ko-KR" : "en-US",
    viewport: { width: 390, height: 812 },
    serviceWorkers: "block",
  });
  await context.addCookies([{ name: "NEXT_LOCALE", value: locale, url: origin.href }]);
  const operations = [];
  await context.route("**/*", async (route) => {
    const url = new URL(route.request().url());
    if (url.origin !== origin.origin) return route.abort();
    if (url.pathname === helperPath)
      return route.fulfill({ contentType: "text/html", body: "<title>IndexedDB recovery fixture</title>" });
    if (!url.pathname.startsWith("/api/")) return route.continue();
    if (url.pathname.startsWith("/api/auth/") && route.request().method() !== "GET" ||
      url.pathname === "/api/sync/push") {
      operations.push(url.pathname);
      return route.fulfill({ status: 503, json: {} });
    }
    if (url.pathname === "/api/auth/devices") return route.fulfill({ json: [{ id: current.deviceId }] });
    if (url.pathname === "/api/auth/profile") return route.fulfill({ json: null });
    if (url.pathname === "/api/sync/pull")
      return route.fulfill({ json: { serverTime: new Date().toISOString(), changes: { titles: [], logs: [] } } });
    return route.fulfill({ json: url.pathname === "/api/logs/page" ? { items: [], nextCursor: null } : [] });
  });
  const helper = await context.newPage();
  await helper.goto(new URL(helperPath, origin).href);
  const prefix = locale === "ko" ? "" : "/en";
  return { context, helper, operations, url: (path) => new URL(prefix + path, origin).href };
}

function setStorage(page, entries) {
  return page.evaluate((entries) => {
    for (const [key, value] of Object.entries(entries)) {
      if (value === null) localStorage.removeItem(key);
      else localStorage.setItem(key, value);
    }
  }, entries);
}

async function openLegacyDatabase(page, version) {
  await page.evaluate((version) => new Promise((resolve, reject) => {
    const request = indexedDB.open("watchlog", version);
    request.onupgradeneeded = () => {
      const db = request.result;
      const stores = [
        ["titles", "id", ["provider", "providerId", "type", "name", "updatedAt"]],
        ["logs", "id", ["titleId", "status", "watchedAt", "updatedAt"]],
        ["history", "id", ["logId", "recordedAt"]],
        ["outbox", "id", ["type", "createdAt", "attempts"]],
        ...(version === 30 ? [["bookClassifications", "isbn13", ["status", "kdcMajor", "fetchedAt"]]] : []),
      ];
      for (const [name, keyPath, indexes] of stores) {
        const store = db.createObjectStore(name, { keyPath });
        for (const index of indexes) store.createIndex(index, index);
      }
    };
    request.onsuccess = () => {
      window.fixtureDb = request.result;
      window.fixtureDb.onversionchange = () => { window.fixtureUpgradeRequested = true; };
      resolve();
    };
    request.onerror = () => reject(request.error);
  }), version);
}

async function expectTryAgain(page, locale) {
  await page.getByRole("button", { name: locale === "ko" ? "다시 확인하기" : "Try again", exact: true })
    .waitFor({ timeout: 7_500 });
}

async function expectPairingPrompt(page, locale) {
  await page.getByText(locale === "ko"
    ? "원래 승인할 때 확인한 기록 연결 코드가 있어요"
    : "I have the record connection code from my original approval", { exact: true })
    .waitFor({ timeout: 6_000 });
}

async function blockedUpgrade(locale, version, withMarker) {
  const { context, helper, url, operations } = await fixture(locale);
  try {
    await openLegacyDatabase(helper, version);
    if (withMarker) await setStorage(helper, state);

    const page = await context.newPage();
    await page.goto(url("/ai/first-record"));
    await helper.waitForFunction(() => window.fixtureUpgradeRequested === true);
    await expectTryAgain(page, locale);
    assert.equal(await page.evaluate((key) => localStorage.getItem(key), marker), withMarker ? previous.deviceId : null);
    await page.reload();
    await expectTryAgain(page, locale);
    assert.deepEqual(operations, []);

    if (withMarker) {
      const account = await context.newPage();
      await account.goto(url("/account?ai_reconnect=1"));
      await expectTryAgain(account, locale);
      assert.equal(await account.getByRole("button", { name: locale === "ko" ? "연결하기" : "Connect", exact: true }).count(), 0);
    }
    await helper.evaluate(() => window.fixtureDb.close());
    await page.getByRole("button", { name: locale === "ko" ? "다시 확인하기" : "Try again", exact: true }).click();
    await expectPairingPrompt(page, locale);
    assert.equal(await page.evaluate((key) => localStorage.getItem(key), marker), null);
    assert.deepEqual(operations, []);
    console.log(`PASS ${locale}: v${version} blocked upgrade ${withMarker ? "with" : "without"} unlink pending`);
  } finally {
    await context.close();
  }
}

async function overlappingTransaction(locale, store, switchDevice) {
  const { context, helper, url, operations } = await fixture(locale);
  try {
    const warm = await context.newPage();
    await warm.goto(url("/ai/first-record"));
    await expectPairingPrompt(warm, locale);
    await warm.close();

    await helper.evaluate(async (store) => {
      window.fixtureDb = await new Promise((resolve, reject) => {
        const request = indexedDB.open("watchlog");
        request.onsuccess = () => resolve(request.result);
        request.onerror = () => reject(request.error);
      });
      await new Promise((resolve, reject) => {
        const tx = window.fixtureDb.transaction("logs", "readwrite");
        tx.objectStore("logs").put({
          id: "previous-log", titleId: "previous-title", status: "DONE",
          title: { id: "previous-title", name: "Private older account fixture", type: "movie" },
          watchedAt: "2026-12-20T00:00:00.000Z", updatedAt: "2026-12-20T00:00:00.000Z",
        });
        tx.oncomplete = resolve;
        tx.onerror = () => reject(tx.error);
      });
      await new Promise((resolve, reject) => {
        const tx = window.fixtureDb.transaction(store, "readwrite");
        window.fixtureCommit = new Promise((done) => { tx.oncomplete = done; });
        const keepOpen = () => {
          const request = tx.objectStore(store).count();
          request.onsuccess = () => {
            resolve();
            if (!window.fixtureRelease) keepOpen();
          };
          request.onerror = () => reject(request.error);
        };
        keepOpen();
      });
    }, store);
    await setStorage(helper, { ...state, [journal]: JSON.stringify({ ...previous, attempt: "fixture" }) });
    const page = await context.newPage();
    await page.goto(url("/ai/first-record"));
    await expectTryAgain(page, locale);
    assert.deepEqual(operations, []);
    if (switchDevice) await setStorage(helper, {
      "watchlog.userId": current.userId,
      "watchlog.deviceId": current.deviceId,
      "watchlog.aiConfirmedBrowser.v1": JSON.stringify(current),
      "watchlog.lastSyncUserId": previous.userId,
    });

    await helper.evaluate(async () => { window.fixtureRelease = true; await window.fixtureCommit; });
    if (switchDevice) {
      await page.reload();
      await expectTryAgain(page, locale);
      assert.equal(await page.evaluate(() => localStorage.getItem("watchlog.deviceId")), current.deviceId);
      const home = await context.newPage();
      await home.goto(url("/"));
      await home.getByRole("status").getByRole("button", { name: locale === "ko" ? "다시 시도" : "Retry", exact: true }).waitFor({ timeout: 7_500 });
      assert.equal(await home.getByText("Private older account fixture").count(), 0);
    } else {
      await page.getByRole("button", { name: locale === "ko" ? "다시 확인하기" : "Try again", exact: true }).click();
      await expectPairingPrompt(page, locale);
      assert.equal(await page.evaluate((key) => localStorage.getItem(key), marker), null);
    }
    assert.deepEqual(operations, []);
    console.log(`PASS ${locale}: v40 ${store} transaction timeout and ${switchDevice ? "new device protection" : "retry"}`);
  } finally {
    await context.close();
  }
}

try {
  const results = await Promise.allSettled([
    blockedUpgrade("ko", 20, true),
    blockedUpgrade("en", 30, false),
    overlappingTransaction("en", "titles", false),
    overlappingTransaction("ko", "outbox", true),
  ]);
  for (const result of results) {
    if (result.status === "rejected") {
      console.error(result.reason);
      process.exitCode = 1;
    }
  }
} finally {
  await browser.close();
}
