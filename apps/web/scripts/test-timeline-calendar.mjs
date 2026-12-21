import assert from "node:assert/strict";
import { chromium } from "playwright";

const base = new URL(process.env.WEB_RUNTIME_URL ?? "http://127.0.0.1:3000");
assert.ok(base.protocol === "http:" && ["127.0.0.1", "localhost", "[::1]"].includes(base.hostname));

const now = "2026-12-21T12:00:00Z";
const identity = { user: "calendar-test-owner", device: "calendar-test-device" };
const nextIdentity = { user: "calendar-other-owner", device: "calendar-other-device" };
const evaluationId = "00000000-0000-4000-8000-000000000324";

function record(id, name, watchedAt, extra = {}) {
  const { type = "movie", posterUrl = null, ...fields } = extra;
  return {
    id, title: { id: `title-${id}`, name, type, posterUrl }, status: "DONE",
    watchedAt, updatedAt: now, createdAt: watchedAt, origin: "LOG", spoiler: false, ...fields,
  };
}

const film = record("film", "Harbor Film", "2026-11-30T12:00:00Z", { posterUrl: base.origin + "/missing-calendar-cover.png" });
const book = record("book", "Paper Book", "2026-11-30T11:00:00Z", { type: "book", status: "IN_PROGRESS" });
const wishlist = record("wish", "Soon Series", "2026-11-30T10:00:00Z", { type: "series", status: "WISHLIST" });
const boundary = record("boundary", "Midnight Film", "2026-11-30T15:00:00Z");
const moved = record("moved", "Moved Film", "2026-11-02T04:00:00Z");
const memory = record("recall", "Winter Light", "2025-12-21T18:00:00Z", {
  note: "synthetic-private-note", place: "HOME", occasion: "ALONE",
});
const filler = Array.from({ length: 49 }, (_, index) =>
  record(`filler-${index}`, `Older film ${index}`, "2026-11-05T12:00:00Z"),
);
const records = [film, book, wishlist, boundary, moved, memory, ...filler];

const zones = {
  "Asia/Seoul": {
    "2026-11": ["2026-10-31T15:00:00Z", "2026-11-30T15:00:00Z"],
    "2026-12": ["2026-11-30T15:00:00Z", "2026-12-31T15:00:00Z"],
    "2027-01": ["2026-12-31T15:00:00Z", "2027-01-31T15:00:00Z"],
  },
  "America/Los_Angeles": {
    "2026-11": ["2026-11-01T07:00:00Z", "2026-12-01T08:00:00Z"],
    "2026-12": ["2026-12-01T08:00:00Z", "2027-01-01T08:00:00Z"],
    "2027-01": ["2027-01-01T08:00:00Z", "2027-02-01T08:00:00Z"],
  },
};

function gate() {
  let resolve;
  const promise = new Promise((done) => { resolve = done; });
  return { promise, resolve };
}

async function fixture(browser, locale, timeZone, options = {}) {
  const context = await browser.newContext({
    locale: locale === "ko" ? "ko-KR" : "en-US", timezoneId: timeZone,
    colorScheme: locale === "ko" ? "light" : "dark",
    viewport: locale === "ko" || options.compact
      ? { width: 390, height: 844 }
      : { width: 1280, height: 900 },
    reducedMotion: "reduce", serviceWorkers: "block",
  });
  await context.addCookies([{ name: "NEXT_LOCALE", value: locale, url: base.href }]);
  await context.addInitScript(({ user, device }) => {
    if (!localStorage.getItem("watchlog.userId")) {
      localStorage.setItem("watchlog.userId", user);
      localStorage.setItem("watchlog.deviceId", device);
      localStorage.setItem("watchlog.pairingCode", "FIXTURE");
    }
  }, identity);
  await context.route("**/*", (route) => new URL(route.request().url()).origin === base.origin
    ? route.fallback() : route.abort());
  const state = { requests: [], events: [], history: [], retries: 0, moved: false, errors: [] };
  await context.route("**/api/**", async (route) => {
    const req = route.request();
    const url = new URL(req.url());
    const owner = req.headers()["x-user-id"];
    const params = url.searchParams;
    const reply = (json, status = 200) => route.fulfill({ json, status });
    if (url.pathname === "/api/logs/calendar/month") {
      const month = params.get("month");
      const cursor = params.get("cursor");
      state.requests.push({ month, cursor, owner, timeZone: params.get("timeZone") });
      assert.equal(params.get("timeZone"), timeZone);
      assert.equal(req.headers()["x-device-id"], owner === identity.user ? identity.device : nextIdentity.device);
      if (owner === identity.user && options.monthGate) {
        await options.monthGate.promise;
      }
      if (state.returnGate && month === "2026-11") {
        await state.returnGate.promise;
      }
      const [from, to] = zones[timeZone][month];
      if (options.stale && !state.moved && cursor && month === "2026-11") {
        state.moved = true;
        state.retries++;
        return reply({ error: "cursor_stale" }, 409);
      }
      const media = params.get("contentType");
      const snapshot = owner === identity.user ? records.map((row) =>
        row === moved && state.moved ? { ...row, watchedAt: "2026-12-02T03:00:00Z" } : row,
      ) : [];
      const filtered = snapshot.filter(({ watchedAt, status, title }) =>
        Date.parse(watchedAt) >= Date.parse(from) && Date.parse(watchedAt) < Date.parse(to) &&
        (status !== "WISHLIST" || params.get("includeWishlist") === "true") &&
        (media === "all" || (media === "book" ? title.type === "book" : title.type !== "book")),
      ).sort((a, b) => Date.parse(b.watchedAt) - Date.parse(a.watchedAt) || (a.id < b.id ? 1 : -1));
      const offset = cursor ? Number(cursor) : 0;
      const limit = Number(params.get("limit"));
      const complete = offset + limit >= filtered.length;
      return reply({
        items: filtered.slice(offset, offset + limit), from, to, asOf: now,
        nextCursor: complete ? null : String(offset + limit), complete,
      });
    }
    if (url.pathname === "/api/logs/calendar/recall") {
      const eligible = options.recall && owner === identity.user;
      const window = Object.hasOwn(options, "recallWindow") ? options.recallWindow : "year";
      return reply({
        eligibility: eligible ? "eligible" : "ineligible", policyVersion: "v1", evaluationId,
        evaluatedAt: now, localDate: "2026-12-21", weekStart: "2026-12-21",
        candidate: eligible ? { window, record: memory } : null,
      });
    }
    if (url.pathname === "/api/nalytic/events") {
      const event = req.postDataJSON();
      if (/^(calendar_|recall_)/.test(event.eventName)) {
        state.events.push({ ...event, owner });
        if (state.failMonth && event.eventName === "calendar_month_change") return reply({}, 503);
      }
      return reply({ accepted: true });
    }
    if (url.pathname === "/api/sync/pull") return reply({ serverTime: now, changes: { titles: [], logs: [] } });
    if (url.pathname === "/api/logs/page") return reply({ items: [], nextCursor: null });
    if (url.pathname.startsWith("/api/titles/")) {
      const title = records.find((row) => row.title.id === url.pathname.split("/").at(-1))?.title;
      return reply(title ?? {});
    }
    if (url.pathname === "/api/logs") return reply(records.filter((row) => row.title.id === params.get("titleId")));
    if (url.pathname.endsWith("/history")) {
      const id = url.pathname.split("/").at(-2);
      state.history.push(id);
      const marker = records.find((row) => row.id === id);
      return reply(marker ? [{
        id: `history-${id}`, logId: id, status: "DONE", watchedAt: marker.watchedAt,
        recordedAt: now, note: "Synthetic previous revision", spoiler: false,
      }] : []);
    }
    return reply(url.pathname === "/api/auth/profile" ? null : []);
  });
  await context.route(base.origin + "/missing-calendar-cover.png", (route) => route.fulfill({ status: 404 }));
  const page = await context.newPage();
  await page.clock.setFixedTime(new Date(now));
  page.on("pageerror", (error) => state.errors.push(error.message));
  page.setDefaultTimeout(8000);
  return { context, page, state, path: locale === "ko" ? "/timeline" : "/en/timeline" };
}

async function checkViewSwitch(page, locale, calendar) {
  const view = page.getByRole("group", { name: locale === "ko" ? "타임라인 보기" : "Timeline view" });
  const names = locale === "ko" ? ["목록", "달력"] : ["List", "Calendar"];
  for (const [index, name] of names.entries()) {
    const button = view.getByRole("button", { name, exact: true });
    await button.waitFor();
    assert.equal(await button.getAttribute("aria-pressed"), String(index === (calendar ? 1 : 0)));
    assert.equal(await button.locator('svg[aria-hidden="true"]').count(), 1);
  }
  const [list, month] = await view.getByRole("button").evaluateAll((buttons) =>
    buttons.map((button) => button.getBoundingClientRect().toJSON()),
  );
  assert.ok(list.height >= 48 && list.height === month.height);
  assert.ok(list.top === month.top && Math.abs(list.width - month.width) < 1);
}

const browser = await chromium.launch({ executablePath: process.env.PLAYWRIGHT_EXECUTABLE_PATH });
const day = (page, value) => page.locator(`button[data-calendar-day="${value}"]`);
const eventCount = (state, name) => state.events.filter((event) => event.eventName === name).length;
try {
  const { page, context, state, path } = await fixture(browser, "ko", "Asia/Seoul", { stale: true, recall: true });
  try {
    await page.goto(new URL(path, base).href, { waitUntil: "domcontentloaded" });
    await checkViewSwitch(page, "ko", false);
    await page.getByRole("button", { name: "달력", exact: true }).press("Enter");
    await page.getByRole("button", { name: "이전 달" }).waitFor();
    await checkViewSwitch(page, "ko", true);
    await page.getByRole("button", { name: "이전 달" }).click();
    const nov30 = day(page, "2026-11-30");
    await page.waitForFunction(() => document.querySelector('[data-calendar-day="2026-11-30"]')
      ?.getAttribute("aria-label")?.includes("기록 2건"));
    assert.deepEqual(state.requests.filter((r) => r.month === "2026-11").map((r) => r.cursor), [null, "50", null, "50"]);
    assert.equal(state.retries, 1);
    assert.equal(await day(page, "2026-11-02").getAttribute("aria-label").then((label) => label.includes("기록")), false);
    await nov30.getByText("Harbor Film").waitFor();
    await nov30.getByText("+1", { exact: true }).waitFor();
    await page.getByRole("checkbox", { name: "아껴둔 이야기 포함" }).check();
    await nov30.getByText("+2", { exact: true }).waitFor();

    await day(page, "2026-11-29").press("ArrowRight");
    assert.equal(await page.evaluate(() => document.activeElement.dataset.calendarDay), "2026-11-30");
    await nov30.press("Enter");
    const panelHeading = page.getByRole("heading", { name: /11월 30일/ });
    await panelHeading.waitFor();
    assert.equal(await panelHeading.evaluate((node) => node === document.activeElement), true);
    await panelHeading.press("Escape");
    assert.equal(await nov30.evaluate((node) => node === document.activeElement), true);
    await nov30.press("Enter");

    const detailLink = page.getByRole("link", { name: "Harbor Film", exact: true });
    await detailLink.scrollIntoViewIfNeeded();
    await page.waitForFunction(() => window.scrollY > 0);
    const linkOffset = await detailLink.evaluate((link) => link.getBoundingClientRect().top);
    const dayEvents = eventCount(state, "calendar_day_select");
    await detailLink.click();
    await page.getByText("Synthetic previous revision").waitFor();
    assert.ok(state.history.includes(film.id));
    const returned = gate();
    state.returnGate = returned;
    try {
      await page.getByRole("link", { name: "달력으로 돌아가기" }).click();
      await page.getByText("이달 기록을 불러오고 있어요.", { exact: true }).waitFor();
    } finally {
      returned.resolve();
      state.returnGate = null;
    }
    await page.waitForFunction(() => document.activeElement?.id === "calendar-record-film");
    assert.ok(Math.abs((await detailLink.evaluate((link) => link.getBoundingClientRect().top)) - linkOffset) < 24);
    assert.equal(await page.getByRole("checkbox").isChecked(), true);
    assert.equal(eventCount(state, "calendar_open"), 1);
    assert.equal(eventCount(state, "calendar_day_select"), dayEvents);
    assert.match(page.url(), /day=2026-11-30/);

    const recallLink = page.getByRole("link", { name: "Winter Light" });
    await recallLink.click();
    await page.getByTestId("record-history").getByText("Synthetic previous revision").waitFor();
    await page.waitForFunction(() => document.activeElement?.id === "record-history");
    await page.goBack();
    await page.getByRole("button", { name: "회상 카드 닫기" }).click();
    await page.reload();
    await page.getByRole("heading", { name: /11월/ }).first().waitFor();
    assert.equal(await recallLink.count(), 0);

    await page.getByRole("button", { name: "다음 달" }).click();
    await day(page, "2026-12-01").getByText("Midnight Film").waitFor();
    await day(page, "2026-12-02").getByText("Moved Film").waitFor();
    await page.getByRole("button", { name: "책", exact: true }).click();
    await page.getByText("이달에 남겨둔 기록이 아직 없어요.").waitFor();
    assert.equal(await day(page, "2026-12-01").getByText("Midnight Film").count(), 0);
    await page.getByRole("button", { name: "전체", exact: true }).click();
    await day(page, "2026-12-01").getByText("Midnight Film").waitFor();
    await context.setOffline(true);
    await page.getByText(/오프라인이에요/).waitFor();
    await page.getByRole("button", { name: "다음 달" }).click();
    await page.getByRole("heading", { name: /2027년 1월/ }).waitFor();
    assert.equal(await page.getByText("이달에 남겨둔 기록이 아직 없어요.").count(), 0);
    await context.setOffline(false);
    await page.getByText("이달에 남겨둔 기록이 아직 없어요.").waitFor();

    await page.waitForTimeout(150);
    assert.ok(eventCount(state, "recall_eligibility") >= 1);
    assert.equal(eventCount(state, "recall_impression"), 1);
    assert.equal(eventCount(state, "recall_detail_open"), 1);
    for (const event of state.events) {
      if (event.eventName.startsWith("calendar_")) assert.deepEqual(event.properties, {});
      if (event.eventName.startsWith("recall_") && event.eventName !== "recall_eligibility") {
        assert.deepEqual(event.properties, { evaluationId, policyVersion: "v1" });
      }
      assert.doesNotMatch(JSON.stringify(event.properties), /synthetic-private-note|Harbor Film|2026-11-30|calendar-test-owner/);
    }
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    assert.deepEqual(state.errors, []);
    console.log("PASS KO 390px: cursor restart at page 2, filters, focus/scroll restore, exact recall history, weekly dismissal, offline and empty");
  } finally {
    await context.close();
  }

  for (const [locale, copy] of Object.entries({
    ko: {
      heading: "다시 꺼내 보는 기억", dismiss: "회상 카드 닫기", toggle: "아껴둔 이야기 포함",
      calendar: "달력", count: /기록 3건/,
      timing: ["1년 전 이맘때", "반년 전 이맘때", "한 달 전 이맘때"],
    },
    en: {
      heading: "A memory from your timeline", dismiss: "Dismiss memory card", toggle: "Include saved for later",
      calendar: "Calendar", count: /3 records/,
      timing: ["Around a year ago", "Around six months ago", "Around a month ago"],
    },
  })) {
    const options = { compact: true, recall: true, recallWindow: "year" };
    const { page, context, state, path } = await fixture(browser, locale, "Asia/Seoul", options);
    try {
      await page.goto(new URL(path + "?view=calendar&month=2026-11", base).href, { waitUntil: "domcontentloaded" });
      const date = day(page, "2026-11-30");
      await date.getByText("+1", { exact: true }).waitFor();
      const toggle = page.getByRole("checkbox", { name: copy.toggle });
      await toggle.press("Space");
      await date.getByText("+2", { exact: true }).waitFor();
      assert.match(await date.getAttribute("aria-label"), copy.count);
      assert.equal(await toggle.evaluate((input) => {
        const label = input.labels[0];
        return label.clientWidth >= label.scrollWidth && label.getBoundingClientRect().right <= innerWidth;
      }), true);
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);

      const recall = page.getByRole("region", { name: copy.heading, exact: true });
      await recall.getByText(copy.timing[0], { exact: true }).waitFor();
      const windows = ["six_months", "month", undefined, "constructor", { toString: null }];
      for (const [index, window] of windows.entries()) {
        options.recallWindow = window;
        await page.reload({ waitUntil: "domcontentloaded" });
        await recall.getByRole("link", { name: "Winter Light", exact: true }).waitFor();
        if (index < 2) {
          const timing = recall.getByText(copy.timing[index + 1], { exact: true });
          assert.equal(await recall.getAttribute("aria-describedby"), await timing.getAttribute("id"));
          assert.equal(await timing.isVisible(), true);
        } else {
          assert.equal(await recall.getAttribute("aria-describedby"), null);
          for (const label of copy.timing) {
            assert.equal(await recall.getByText(label, { exact: true }).count(), 0);
          }
        }
      }

      await recall.getByRole("button", { name: copy.dismiss, exact: true }).press("Enter");
      await recall.waitFor({ state: "hidden" });
      const selectedView = page.getByRole("button", { name: copy.calendar, exact: true, pressed: true });
      assert.equal(await selectedView.evaluate((node) => node === document.activeElement), true);
      const key = "watchlog.timelineCalendar.dismissed." + identity.user;
      assert.deepEqual(await page.evaluate((key) => JSON.parse(localStorage.getItem(key)), key), {
        weekStart: "2026-12-21", ids: ["recall"],
      });
      const evaluated = page.waitForResponse((response) => response.url().includes("/calendar/recall") && response.ok());
      await page.reload({ waitUntil: "domcontentloaded" });
      await evaluated;
      await date.getByText("+2", { exact: true }).waitFor();
      assert.equal(await recall.count(), 0);
      assert.deepEqual(state.errors, []);
      console.log(`PASS ${locale.toUpperCase()} 390px: wishlist 2→3, all recall windows and fallbacks, keyboard dismissal and weekly suppression`);
    } finally {
      await context.close();
    }
  }

  const paused = gate();
  const english = await fixture(browser, "en", "America/Los_Angeles", { monthGate: paused });
  try {
    const { page, context, state, path } = english;
    await page.goto(new URL(path + "?view=calendar&month=2026-11", base).href, { waitUntil: "domcontentloaded" });
    await page.getByText("Loading records for this month.").waitFor();
    await checkViewSwitch(page, "en", true);
    assert.equal(await page.getByText("You haven’t kept any records this month yet.").count(), 0);
    paused.resolve();
    await day(page, "2026-11-30").getByText("+2", { exact: true }).waitFor();
    await day(page, "2026-11-30").press("Enter");
    assert.ok(await page.getByRole("heading", { name: /November 30, 2026/ }).isVisible());
    await page.getByRole("link", { name: "Midnight Film" }).waitFor();
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    state.failMonth = true;
    const eventRequest = page.waitForRequest((req) =>
      req.url().endsWith("/api/nalytic/events") && req.postDataJSON()?.eventName === "calendar_month_change",
    );
    await page.getByRole("button", { name: "Next month" }).click();
    const firstAttempt = (await eventRequest).postDataJSON();
    await context.setOffline(true);
    await page.getByText(/You’re offline/).waitFor();
    await page.waitForFunction(() => Object.keys(localStorage)
      .filter((key) => key.startsWith("watchlog.timelineCalendar.event."))
      .map((key) => JSON.parse(localStorage.getItem(key)))
      .some((event) => event.name === "recall_eligibility" &&
        event.properties.eligibility === "unknown" && !event.properties.complete));
    state.failMonth = false;
    const resend = page.waitForRequest((req) =>
      req.url().endsWith("/api/nalytic/events") && req.postDataJSON()?.eventId === firstAttempt.eventId,
    );
    await context.setOffline(false);
    const repeated = (await resend).postDataJSON();
    assert.equal(repeated.occurredAt, firstAttempt.occurredAt);
    assert.equal(repeated.sessionId, firstAttempt.sessionId);
    assert.ok(state.events.some((event) => event.eventName === "recall_eligibility" &&
      event.properties.eligibility === "ineligible" && event.properties.complete));
    assert.equal(await day(page, "2026-12-01").getByText("Midnight Film").count(), 0);
    assert.equal(state.requests.every((request) => request.timeZone === "America/Los_Angeles"), true);
    assert.deepEqual(state.errors, []);
    console.log("PASS EN desktop dark: Los Angeles boundary, loading without false empty, and same-event replay");
  } finally {
    paused.resolve();
    await english.context.close();
  }

  const late = gate();
  const guarded = await fixture(browser, "en", "Asia/Seoul", { monthGate: late });
  try {
    const { page, context, state, path } = guarded;
    const started = page.waitForRequest((req) => req.url().includes("/calendar/month"));
    await page.goto(new URL(path + "?view=calendar&month=2026-11", base).href, { waitUntil: "domcontentloaded" });
    await started;
    await page.evaluate(({ user, device }) => {
      localStorage.setItem("watchlog.userId", user);
      localStorage.setItem("watchlog.deviceId", device);
      window.dispatchEvent(new Event("auth:changed"));
    }, nextIdentity);
    await page.getByText("You haven’t kept any records this month yet.").waitFor();
    late.resolve();
    await page.waitForTimeout(200);
    assert.equal(await day(page, "2026-11-30").getByText("Harbor Film").count(), 0);
    assert.ok(state.requests.some(({ owner }) => owner === nextIdentity.user));
    assert.deepEqual(state.errors, []);
    console.log("PASS: previous device’s late month response discarded");
  } finally {
    late.resolve();
    await guarded.context.close();
  }
} finally {
  await browser.close();
}
