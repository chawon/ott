import assert from "node:assert/strict";
import { chromium } from "playwright";

const origin = new URL(process.env.WEB_RUNTIME_URL ?? "http://127.0.0.1:3000");
assert.ok(
  origin.protocol === "http:" &&
    ["127.0.0.1", "localhost", "[::1]"].includes(origin.hostname),
);

const identity = {
  userId: "fixture-account-328",
  deviceId: "fixture-browser-328",
  pairingCode: "FIX328XX",
};
const date = "2026-12-20T00:00:00.000Z";
const emptyChanges = { serverTime: date, changes: { logs: [], titles: [] } };
const browser = await chromium.launch();

function expectedEmpty(page, locale, destination) {
  return destination === "home"
    ? page.getByTestId("home-first-record")
    : page.getByText(
        locale === "ko"
          ? "첫 기록을 남겨보세요. 타임라인이 바로 시작돼요."
          : "Leave your first record. Your timeline starts here.",
        { exact: true },
      );
}

async function signalled(promise, label) {
  let timer;
  try {
    return await Promise.race([
      promise,
      new Promise((_, reject) => {
        timer = setTimeout(
          () => reject(new Error(`Timed out waiting for ${label}`)),
          6500,
        );
      }),
    ]);
  } finally {
    clearTimeout(timer);
  }
}

async function testContext(locale) {
  const ko = locale === "ko";
  const context = await browser.newContext({
    locale: ko ? "ko-KR" : "en-US",
    viewport: { width: 390, height: 844 },
    serviceWorkers: "block",
    userAgent:
      "Mozilla/5.0 (Linux; Android 15; Test WebView; wv) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/146.0 Mobile Safari/537.36",
  });
  await context.addCookies([
    { name: "NEXT_LOCALE", value: locale, url: origin.href },
  ]);
  await context.addInitScript((auth) => {
    if (localStorage.getItem("328-fixture-seeded")) return;
    localStorage.setItem("328-fixture-seeded", "1");
    for (const [key, value] of Object.entries(auth))
      localStorage.setItem(`watchlog.${key}`, value);
  }, identity);
  return context;
}

async function disconnectWhileReading(locale, destination) {
  const ko = locale === "ko";
  const prefix = ko ? "" : "/en";
  const context = await testContext(locale);
  const removed = Promise.withResolvers();
  const deleteResponse = Promise.withResolvers();
  const readStarted = Promise.withResolvers();
  const readResponse = Promise.withResolvers();
  const pullResponse = Promise.withResolvers();

  await context.route("**/*", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    if (url.origin !== origin.origin) return route.abort();
    if (!url.pathname.startsWith("/api/")) return route.continue();
    const routePath = url.pathname.slice(4);
    assert.notEqual(routePath, "/auth/account");
    if (routePath === "/auth/devices/all" && request.method() === "DELETE") {
      removed.resolve();
      await deleteResponse.promise;
      return route.fulfill({ status: 200 });
    }
    if (routePath === "/auth/devices") {
      return route.fulfill({
        json: [{ id: identity.deviceId, createdAt: date, lastSeenAt: date }],
      });
    }
    if (routePath === "/sync/pull") {
      await pullResponse.promise;
      return route.fulfill({ json: emptyChanges }).catch(() => {});
    }
    if (routePath === (destination === "timeline" ? "/logs/page" : "/logs")) {
      readStarted.resolve();
      await readResponse.promise;
      return route
        .fulfill({
          json:
            destination === "timeline" ? { items: [], nextCursor: null } : [],
        })
        .catch(() => {});
    }
    return route.fulfill({ json: routePath === "/auth/profile" ? null : [] });
  });

  try {
    const page = await context.newPage();
    page.setDefaultTimeout(6000);
    page.on("dialog", (dialog) => {
      if (dialog.type() === "beforeunload")
        void dialog.dismiss().catch(() => {});
      else void dialog.accept().catch(() => {});
    });
    await page.goto(`${origin.origin}${prefix}/account`);
    await page.evaluate(() => {
      window.cancelFixtureReload = (event) => {
        event.preventDefault();
        event.returnValue = true;
      };
      window.addEventListener("beforeunload", window.cancelFixtureReload);
    });
    await page
      .getByRole("button", {
        name: ko ? "모든 기기 연결 해제" : "Unlink all devices",
      })
      .click();
    await signalled(removed.promise, "the unlink request");

    const path =
      destination === "timeline" ? `${prefix}/timeline` : prefix || "/";
    const name =
      destination === "timeline"
        ? ko
          ? "타임라인"
          : "Timeline"
        : ko
          ? "홈"
          : "Home";
    await page
      .getByRole("link", { name, exact: true })
      .filter({ visible: true })
      .click();
    await page.waitForURL(`${origin.origin}${path}`);
    await signalled(readStarted.promise, "the previous timeline read");
    deleteResponse.resolve();
    await page.waitForFunction(
      () => localStorage.getItem("watchlog.userId") === null,
    );
    const empty = expectedEmpty(page, locale, destination);
    await empty.waitFor({ timeout: 2500 }).catch(async () => {
      const skeleton =
        destination === "home"
          ? await page
              .getByRole("status", {
                name: ko ? "기록을 불러오는 중" : "Loading your records",
              })
              .count()
          : await page.locator("output.sr-only").count();
      assert.fail(
        `${locale} ${destination} still waiting after local auth reset with an old read pending (loading marker count ${skeleton})`,
      );
    });
    readResponse.resolve();
    pullResponse.resolve();
    await page.evaluate(() =>
      window.removeEventListener("beforeunload", window.cancelFixtureReload),
    );
    await page
      .getByRole("link", { name: ko ? "내 공간" : "My space", exact: true })
      .filter({ visible: true })
      .click();
    await page.waitForURL(`${origin.origin}${prefix}/account`);
    await page.goBack();
    await page.waitForURL(`${origin.origin}${path}`);
    await empty.waitFor();
    await page.reload({ waitUntil: "domcontentloaded" });
    await page.waitForURL(`${origin.origin}${path}`);
    assert.equal(await page.evaluate(() => localStorage.getItem("watchlog.userId")), null);
    await empty.waitFor();
    console.log(
      `PASS ${locale} ${destination}: disconnect clears loading while an old read is held`,
    );
  } finally {
    deleteResponse.resolve();
    readResponse.resolve();
    pullResponse.resolve();
    await context.close();
  }
}

async function retryWithoutAssumingEmpty(locale, destination) {
  const ko = locale === "ko";
  const prefix = ko ? "" : "/en";
  const context = await testContext(locale);
  let fail = true;
  await context.route("**/*", async (route) => {
    const url = new URL(route.request().url());
    if (url.origin !== origin.origin) return route.abort();
    if (!url.pathname.startsWith("/api/")) return route.continue();
    if (url.pathname === "/api/auth/profile")
      return route.fulfill({ json: null });
    if (
      url.pathname === "/api/sync/pull" ||
      url.pathname === "/api/logs/page"
    ) {
      if (fail) return route.fulfill({ status: 503, json: {} });
      return route.fulfill({
        json: url.pathname.endsWith("/pull")
          ? emptyChanges
          : { items: [], nextCursor: null },
      });
    }
    return route.fulfill({ json: [] });
  });
  try {
    const page = await context.newPage();
    page.setDefaultTimeout(6500);
    const path =
      destination === "timeline" ? `${prefix}/timeline` : prefix || "/";
    await page.goto(origin.origin + path);
    const recovery = page
      .getByRole("status")
      .filter({
        hasText: ko
          ? "기록을 불러오지 못했어요"
          : destination === "timeline"
            ? "Could not load records from the server."
            : "Couldn’t load your records",
      });
    await recovery.waitFor();
    const empty = expectedEmpty(page, locale, destination);
    assert.equal(await empty.count(), 0);
    assert.equal(
      await page.evaluate(() => localStorage.getItem("watchlog.deviceId")),
      identity.deviceId,
    );
    fail = false;
    await recovery.getByRole("button").click();
    await empty.waitFor();
    console.log(
      `PASS ${locale} ${destination}: a failed read stays unknown until retry confirms zero`,
    );
  } finally {
    await context.close();
  }
}

let failures = 0;
try {
  for (const check of [disconnectWhileReading, retryWithoutAssumingEmpty]) {
    for (const locale of ["ko", "en"]) {
      for (const page of ["home", "timeline"]) {
        try {
          await check(locale, page);
        } catch (error) {
          failures++;
          console.error(error);
        }
      }
    }
  }
} finally {
  await browser.close();
}
assert.equal(failures, 0);
