import assert from "node:assert/strict";
import { chromium } from "playwright";

const base = new URL(process.env.WEB_RUNTIME_URL ?? "http://127.0.0.1:3000");
assert.ok(
  base.protocol === "http:" && ["127.0.0.1", "localhost", "[::1]"].includes(base.hostname),
  "AI copy verification uses an isolated local origin",
);

const timestamp = "2026-12-03T15:00:00Z";
const records = [
  { name: "Harbor Film", type: "movie", status: "DONE", rating: 5, place: "HOME", occasion: "ALONE", note: "synthetic-memo" },
  { name: "Paper Book", type: "book", status: "IN_PROGRESS", rating: 3 },
  { name: "Future Series", type: "series", status: "WISHLIST" },
  { name: "Deleted record", type: "movie", status: "DONE", deletedAt: timestamp },
].map(({ name, type, ...record }, index) => ({
  id: "synthetic-record-id-" + index,
  titleId: "synthetic-title-id-" + index,
  title: { id: "synthetic-title-id-" + index, name, type },
  spoiler: false,
  watchedAt: timestamp,
  createdAt: timestamp,
  updatedAt: timestamp,
  ...record,
}));

const copy = {
  ko: {
    account: "내 공간", path: "/account", retry: "다시 열기",
    offline: "지금은 오프라인이에요", instructions: /인터넷 연결을 확인한 뒤 다시 열어 주세요/,
    heading: "AI 추천 질문 복사", button: "추천 질문 복사",
    empty: "기록을 하나 남기면", first: "기록 남기기", manual: "직접 복사할 질문",
  },
  en: {
    account: "My space", path: "/en/account", retry: "Try again",
    offline: "You’re offline right now", instructions: /Check your internet connection, then try again/,
    heading: "Copy a recommendation prompt", button: "Copy recommendation prompt",
    empty: "Leave your first record", first: "Leave a record", manual: "Prompt to copy manually",
  },
};

async function assertClipboard(page, button, expected) {
  await page.evaluate(() => navigator.clipboard.writeText("copy-sentinel"));
  await button.press("Enter");
  await page.waitForFunction((text) => navigator.clipboard.readText().then((value) => value === text), expected);
  assert.equal(await page.evaluate(() => navigator.clipboard.readText()), expected);
}

const browser = await chromium.launch();
try {
  for (const locale of ["ko", "en"]) {
    const sample = copy[locale];
    const context = await browser.newContext({
      locale,
      viewport: { width: 360, height: 700 },
      colorScheme: locale === "ko" ? "dark" : "light",
      permissions: ["clipboard-read", "clipboard-write"],
    });
    try {
      if (locale === "en") {
        await context.addInitScript((time) => {
          localStorage.setItem("watchlog.userId", "synthetic-account-id");
          localStorage.setItem("watchlog.deviceId", "synthetic-device-id");
          localStorage.setItem("watchlog.pairingCode", "SYNTHETICCODE");
          localStorage.setItem("watchlog.lastSyncAt", time);
        }, timestamp);
      }
      const events = [];
      await context.route("**/api/**", (route) => {
        const request = route.request();
        const path = new URL(request.url()).pathname;
        if (path === "/api/nalytic/events") {
          const body = request.postDataJSON();
          if (body?.eventName === "ai_prompt_copy") events.push({ body, headers: request.headers() });
        }
        return route.fulfill({
          json: path === "/api/auth/devices" ? []
            : path === "/api/sync/pull" ? { serverTime: timestamp, changes: { logs: [], titles: [] } }
            : {},
        });
      });
      const page = await context.newPage();
      const accountUrl = new URL(sample.path, base).href;
      await page.goto(accountUrl);
      const section = page.getByRole("region", { name: sample.heading });
      const action = section.getByRole("button", { name: sample.button });
      await section.getByText(new RegExp(sample.empty)).waitFor();
      assert.equal(await action.count(), 0);
      assert.ok(await section.getByRole("button", { name: sample.first }).isVisible());
      await page.waitForFunction(() => Boolean(navigator.serviceWorker.controller));

      await context.setOffline(true);
      const emptyPage = await context.newPage();
      assert.equal((await emptyPage.goto(accountUrl)).fromServiceWorker(), true);
      const emptySection = emptyPage.getByRole("region", { name: sample.heading });
      await emptySection.getByText(new RegExp(sample.empty)).waitFor();
      assert.equal(await emptySection.getByRole("button", { name: sample.button }).count(), 0);
      await emptyPage.close();
      await context.setOffline(false);

      await page.evaluate(async (rows) => {
        const database = await new Promise((resolve, reject) => {
          const request = indexedDB.open("watchlog");
          request.onsuccess = () => resolve(request.result);
          request.onerror = () => reject(request.error);
        });
        await new Promise((resolve, reject) => {
          const tx = database.transaction("logs", "readwrite");
          const table = tx.objectStore("logs");
          for (const row of rows) table.put(row);
          tx.oncomplete = () => resolve();
          tx.onerror = () => reject(tx.error);
        });
        database.close();
        window.dispatchEvent(new Event("sync:updated"));
      }, records);
      await action.waitFor();

      const optional = section.getByRole("checkbox");
      assert.equal(await optional.isChecked(), false);
      assert.ok(await section.evaluate((node) => node.scrollWidth <= node.clientWidth));

      const copied = () => page.evaluate(() => navigator.clipboard.readText());
      const onlineResponse = page.waitForResponse((res) =>
        res.url().endsWith("/api/nalytic/events") &&
        res.request().postDataJSON()?.eventName === "ai_prompt_copy",
      );
      await action.click();
      await onlineResponse;
      const basic = await copied();
      assert.deepEqual(events[0].body.properties, { success: true, includeContext: false });
      assert.equal(events[0].headers["x-user-id"], undefined);
      assert.equal(events[0].headers["x-client-id"], undefined);
      assert.match(basic, /Harbor Film/);
      assert.match(basic, /Paper Book/);
      assert.match(basic, /Future Series/);
      assert.doesNotMatch(basic, /Deleted record|synthetic-|SYNTHETICCODE|2026-12-03/);
      assert.match(basic, locale === "ko" ? /영화 · 봤어요 · 최고예요/ : /Movie · Watched · Excellent/);
      assert.match(basic, locale === "ko" ? /책 · 읽는 중 · 무난해요/ : /Book · Reading · Not bad/);

      await context.setOffline(true);
      await page.evaluate(() => navigator.clipboard.writeText("offline-sentinel"));
      await action.click();
      await page.waitForFunction((expected) => navigator.clipboard.readText().then((text) => text === expected), basic);
      assert.equal(await copied(), basic);
      await optional.press("Space");
      assert.equal(await optional.isChecked(), true);
      await action.click();
      await page.waitForFunction(() => navigator.clipboard.readText().then((text) => text.includes("synthetic-memo")));
      const selected = await copied();
      assert.match(selected, locale === "ko" ? /장소 집 · 상황 혼자 · 메모 synthetic-memo/ : /Place Home · Occasion Alone · Note synthetic-memo/);
      assert.doesNotMatch(selected, /Deleted record|synthetic-(record|title|account|device)-id|SYNTHETICCODE/);
      assert.equal(events.length, 1, "Offline copying does not send an event");

      await page.evaluate(() => {
        Object.defineProperty(navigator.clipboard, "writeText", {
          value: () => Promise.reject(new DOMException("synthetic refusal", "NotAllowedError")),
        });
      });
      await action.click();
      const manual = section.getByRole("textbox", { name: sample.manual });
      await manual.waitFor();
      assert.equal(await manual.inputValue(), selected);
      await optional.press("Space");
      assert.equal(await manual.count(), 0, "Turning off optional fields removes the private fallback");
      await action.click();
      await manual.waitFor();
      assert.equal(await manual.inputValue(), basic);

      await page.close();
      const cold = await context.newPage();
      const start = await cold.goto(base.href);
      assert.equal(start.fromServiceWorker(), true);
      assert.ok(await cold.getByRole("heading", { name: copy.ko.offline, exact: true }).isVisible());
      assert.ok(await cold.getByText(copy.ko.instructions).isVisible());
      if (locale === "en") {
        const localized = await context.newPage();
        assert.equal((await localized.goto(new URL("/en", base).href)).fromServiceWorker(), true);
        assert.ok(await localized.getByRole("heading", { name: sample.offline, exact: true }).isVisible());
        assert.ok(await localized.getByText(sample.instructions).isVisible());
        await localized.close();
      }
      await cold.getByRole("link", { name: sample.account, exact: true }).press("Enter");
      await cold.getByRole("heading", { name: sample.account, exact: true }).waitFor();
      assert.ok(await cold.getByText(sample.offline, { exact: true }).isVisible());
      await cold.waitForURL(accountUrl);
      assert.equal(await cold.locator("html").getAttribute("lang"), locale);
      const offlineCopy = cold.getByRole("region", { name: sample.heading });
      const offlineAction = offlineCopy.getByRole("button", { name: sample.button });
      const offlineOption = offlineCopy.getByRole("checkbox");
      assert.equal(await offlineOption.isChecked(), false);
      await assertClipboard(cold, offlineAction, basic);
      await offlineOption.press("Space");
      await assertClipboard(cold, offlineAction, selected);

      const direct = await cold.goto(accountUrl);
      assert.equal(direct.fromServiceWorker(), true);
      assert.equal(await offlineOption.isChecked(), false, "fresh offline navigation resets consent");
      await cold.evaluate(() => {
        Object.defineProperty(navigator.clipboard, "writeText", {
          value: () => Promise.reject(new DOMException("synthetic refusal", "NotAllowedError")),
        });
      });
      await offlineAction.press("Enter");
      assert.equal(await offlineCopy.getByRole("textbox", { name: sample.manual }).inputValue(), basic);
      assert.ok(await offlineCopy.evaluate((node) => node.scrollWidth <= node.clientWidth));
      assert.equal(events.length, 1, "offline pages do not send copy events");

      const cachePaths = await cold.evaluate(async () => {
        const revision = (await caches.keys()).find((name) => name.startsWith("ottline-cache-v8-"));
        if (!revision) throw new Error("Missing offline cache revision");
        const cache = await caches.open(revision);
        return (await cache.keys()).map(({ url }) => new URL(url).pathname);
      });
      assert.ok(cachePaths.includes("/offline/account-app.js"));
      assert.ok(cachePaths.every((path) =>
        path.startsWith("/offline/") || path.startsWith("/brand/v2/") || path === "/favicon.ico",
      ));

      await context.setOffline(false);
      await cold.getByRole("link", { name: sample.retry, exact: true }).press("Enter");
      await cold.locator("#offline-account").waitFor({ state: "detached" });
      assert.equal(await offlineOption.isChecked(), false);
      await assertClipboard(cold, offlineAction, basic);
      console.log("PASS " + locale + ": warm and fresh offline copy, locale links and direct entry, empty state, consent, manual copy, cache isolation and reconnection");
    } finally {
      await context.close();
    }
  }
} finally {
  await browser.close();
}
