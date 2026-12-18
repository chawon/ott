/** Exercise the production Home and its IndexedDB against a disposable API fixture. */
import assert from "node:assert/strict";
import { mkdir } from "node:fs/promises";
import { join } from "node:path";
import { setTimeout as delay } from "node:timers/promises";
import { chromium } from "playwright";

const base = new URL(process.env.WEB_RUNTIME_URL ?? "http://127.0.0.1:3000");
assert.ok(["127.0.0.1", "localhost", "[::1]"].includes(base.hostname));
const output =
  process.env.HOME_RECORD_QA_OUTPUT ?? "/tmp/ottline-home-record-qa";
await mkdir(output, { recursive: true });

const userId = "00000000-0000-4000-8000-000000000001";
const deviceId = "00000000-0000-4000-8000-000000000002";
const checkpoint = "2026-10-01T00:00:00.000Z";
const titleFor = (i, type = "movie") => ({
  id: `00000000-0000-4000-8001-${String(i).padStart(12, "0")}`,
  provider: type === "book" ? "KAKAO" : "LOCAL",
  providerId: `qa-${i}`,
  name: `Home QA story ${i}`,
  type,
  posterUrl:
    type === "book" ? "https://t1.daumcdn.net/lbook/image/12345" : null,
});
const titles = ["movie", "series", "book", "movie", "book", "movie"].map(
  (type, i) => titleFor(i + 1, type),
);
const stories = titles.slice(0, 5).map((title, index) => ({
  id: `00000000-0000-4000-8002-${String(index).padStart(12, "0")}`,
  titleId: title.id,
  titleName: title.name,
  posterUrl: title.posterUrl,
  titleType: title.type,
  titleProvider: title.provider,
  titleProviderId: title.providerId,
  commentCount: index + 1,
  createdAt: checkpoint,
  recentBody: "PUBLIC BODY OMITTED FROM HOME",
}));
const makeLog = (index, status) => ({
  id: `00000000-0000-4000-8003-${String(index).padStart(12, "0")}`,
  titleId: titles[index - 1].id,
  status,
  createdAt: `2026-11-0${index}T02:00:00.000Z`,
  updatedAt: `2026-11-0${index}T02:00:00.000Z`,
  watchedAt: `2026-11-0${7 - index}T02:00:00.000Z`,
  spoiler: false,
  origin: "LOG",
});
const searchTitle = titleFor(9);
const popularTitle = titleFor(10);

async function until(check, message) {
  const deadline = Date.now() + 12_000;
  while (Date.now() < deadline) {
    if (await check()) return;
    await delay(50);
  }
  assert.fail(message);
}

const browser = await chromium.launch();
async function scenario(name, options, run) {
  const { locale = "en", dark = false, width = 390, account = null } = options;
  const context = await browser.newContext({
    viewport: { width, height: 900 },
    locale: locale === "en" ? "en-US" : "ko-KR",
    colorScheme: dark ? "dark" : "light",
    serviceWorkers: "block",
  });
  const errors = [];
  const api = {
    requests: [],
    events: [],
    pushAttempts: 0,
    failedPushes: 0,
    feedStatus: 200,
    stories,
    popular: [popularTitle],
    books: [],
    bookStatus: 200,
    searchTitle,
    pushes: [],
    logs: [],
    titles,
    pullGate: null,
    latestGate: null,
    analyticsGate: null,
  };
  await context.addInitScript(
    ({ locale, account, userId, deviceId, checkpoint }) => {
      if (sessionStorage.getItem("home-qa-seeded")) return;
      sessionStorage.setItem("home-qa-seeded", "1");
      document.cookie = `NEXT_LOCALE=${locale}; path=/`;
      if (!account) return;
      localStorage.setItem("watchlog.userId", userId);
      localStorage.setItem("watchlog.deviceId", deviceId);
      localStorage.setItem("watchlog.pairingCode", "HOME-QA-ONLY");
      const owner = account === "restored" ? userId : "previous-user";
      localStorage.setItem("watchlog.lastSyncUserId", owner);
      localStorage.setItem("watchlog.lastSyncAt", checkpoint);
      localStorage.setItem(
        "watchlog.logCacheCheckpoint.v1",
        JSON.stringify({ userId: owner, since: checkpoint }),
      );
    },
    { locale, account, userId, deviceId, checkpoint },
  );
  await context.route("**/*", async (route) => {
    const req = route.request();
    const url = new URL(req.url());
    if (
      url.hostname === "t1.daumcdn.net" ||
      url.pathname.startsWith("/seasons-qa/")
    ) {
      return route.fulfill({
        contentType: "image/png",
        body: Buffer.from(
          "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aXbgAAAAASUVORK5CYII=",
          "base64",
        ),
      });
    }
    if (url.origin !== base.origin) return route.abort();
    if (!url.pathname.startsWith("/api/")) return route.continue();
    const path = url.pathname.slice(4);
    api.requests.push({ path, query: url.search, method: req.method() });
    const json = (value, status = 200) =>
      route.fulfill({ status, json: value });
    if (path === "/auth/register")
      return json({ userId, deviceId, pairingCode: "HOME-QA-ONLY" });
    if (path === "/auth/profile")
      return json({
        userId,
        nickname: "QA reader",
        personaKey: "cinema_keeper",
      });
    if (path === "/logs") return json([]);
    if (path === "/sync/pull") {
      if (api.pullGate) await api.pullGate.promise;
      return json({
        serverTime: new Date().toISOString(),
        changes: { logs: api.logs, titles: api.logs.length ? api.titles : [] },
      });
    }
    if (path === "/sync/push") {
      api.pushAttempts++;
      if (api.failedPushes > 0) {
        api.failedPushes--;
        return json({ message: "Test retry" }, 503);
      }
      const { changes } = req.postDataJSON();
      api.pushes.push(changes);
      api.logs = changes.logs.map(({ id, updatedAt, payload }) => ({
        ...payload,
        id,
        updatedAt,
        createdAt: updatedAt,
      }));
      api.titles = changes.titles.map(({ id, updatedAt, payload }) => ({
        ...payload,
        id,
        updatedAt,
      }));
      return json({ accepted: changes.logs.map(({ id }) => id), rejected: [] });
    }
    if (path === "/nalytic/events") {
      const event = req.postDataJSON();
      api.events.push(event);
      if (event.eventName === "log_create" && api.analyticsGate)
        await api.analyticsGate.promise;
      return route.fulfill({ status: 204 }).catch(() => {});
    }
    if (path === "/discussions/latest") {
      if (api.latestGate) await api.latestGate.promise;
      return json(api.stories, api.feedStatus).catch(() => {});
    }
    if (path === "/titles/popular" && url.searchParams.get("type") === "book") {
      api.bookLanguage = req.headers()["accept-language"];
      await api.bookGate?.promise;
      return json(api.books, api.bookStatus).catch(() => {});
    }
    if (path === "/titles/popular") return json(api.popular);
    if (path.startsWith("/tmdb/tv/") && api.seasonGate) {
      await api.seasonGate.promise;
      return json(path.endsWith("/seasons") ? api.seasons : []).catch(() => {});
    }
    if (path === "/titles/search") return json([api.searchTitle]);
    if (path === "/discussions/all") return json(stories);
    if (path === "/discussions/connection" || path === "/discussions")
      return json(null);
    if (path.endsWith("/comments")) return json([]);
    if (path.startsWith("/discussions/"))
      return json(stories.find((story) => path.endsWith(story.id)) ?? null);
    if (path.startsWith("/titles/"))
      return json(titles.find(({ id }) => path.endsWith(id)) ?? searchTitle);
    return json([]);
  });

  const page = await context.newPage();
  page.setDefaultTimeout(12_000);
  page.on("pageerror", (error) => errors.push(error.message));
  const prefix = locale === "en" ? "/en" : "";
  const requests = (path) =>
    api.requests.filter((request) => request.path === path);
  const events = (name) =>
    api.events.filter((event) => event.eventName === name);
  const home = () => page.goto(`${base.origin}${prefix || "/"}`);
  const preview = page.getByTestId("home-together-preview");
  const fallback = page.getByTestId("home-together-link");
  const activation = page.getByRole("heading", {
    name: locale === "en" ? "Pick one to start" : "하나만 골라볼까요?",
  });
  const togetherTab = page
    .getByRole("navigation", {
      name: locale === "en" ? "Main navigation" : "주 메뉴",
    })
    .getByRole("link", {
      name: locale === "en" ? "Together" : "함께",
      exact: true,
    })
    .filter({ visible: true });
  try {
    await run({
      page,
      context,
      api,
      requests,
      events,
      home,
      prefix,
      preview,
      fallback,
      activation,
      togetherTab,
    });
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth > innerWidth + 1,
    );
    assert.equal(overflow, false);
    assert.deepEqual(errors, []);
    console.log(`PASS ${name}`);
  } finally {
    api.seasonGate?.resolve();
    api.bookGate?.resolve();
    api.latestGate?.resolve();
    api.pullGate?.resolve();
    api.analyticsGate?.resolve();
    await context.close();
  }
}

async function readRows(page, table) {
  return page.evaluate(
    (name) =>
      new Promise((resolve, reject) => {
        const open = indexedDB.open("watchlog");
        open.onerror = () => reject(open.error);
        open.onsuccess = () => {
          const db = open.result;
          const request = db
            .transaction(name, "readonly")
            .objectStore(name)
            .getAll();
          request.onerror = () => reject(request.error);
          request.onsuccess = () => {
            db.close();
            resolve(request.result);
          };
        };
      }),
    table,
  );
}

function checkAnalytics(event, properties) {
  assert.deepEqual(event.properties, properties);
}

try {
  for (const [locale, width, fromSearch, change] of [
    ["ko", 390, false, "immediate"],
    ["en", 1440, false, "switch"],
    ["en", 390, true, "clear"],
    ["ko", 1440, true, "no poster"],
  ]) {
    await scenario(
      `popular season ${locale} ${width} ${change}`,
      { locale, width, dark: fromSearch },
      async ({ page, api, home, requests }) => {
        const ko = locale === "ko";
        const series = {
          type: "series",
          provider: "TMDB",
          providerId: "77",
          name: ko ? "신호" : "Signal",
          year: 2016,
          posterUrl: "/seasons-qa/series.svg",
        };
        const latestSeason = {
          seasonNumber: 2,
          name: series.name,
          year: 2026,
          posterUrl: change === "no poster" ? null : "/seasons-qa/second.svg",
        };
        api.stories = [];
        api.popular = [
          { ...series, latestSeason },
          { ...series, providerId: "78", name: "Legacy" },
          {
            ...series,
            providerId: "79",
            name: "Single",
            latestSeason: { ...latestSeason, seasonNumber: 1 },
          },
          { ...popularTitle, latestSeason, year: 2016 },
        ];
        api.seasons = [
          { seasonNumber: 1, name: "First", year: 2016 },
          latestSeason,
        ];
        api.seasonGate = Promise.withResolvers();
        await home();
        if (fromSearch) {
          await page
            .getByRole("button", {
              name: ko ? "다른 작품 찾기" : "Find another title",
            })
            .click();
          await page.getByTestId("title-search").focus();
        }
        const scope = fromSearch ? page.getByRole("dialog") : page;
        const card = scope.getByRole("button", { name: series.name });
        await card.waitFor();
        assert.equal(
          requests("/titles/popular").at(-1).query,
          "?limit=12&includeLatestSeason=true",
        );
        const label = ko ? "시즌 2" : "Season 2";
        const poster = latestSeason.posterUrl || series.posterUrl;
        assert.equal((await card.textContent()).split(series.name).length, 2);
        assert.ok((await card.textContent()).includes(`${label} · 2026`));
        assert.equal(await card.locator("img").getAttribute("src"), poster);
        for (const name of ["Legacy", "Single", popularTitle.name]) {
          assert.match(
            await scope.getByRole("button", { name }).textContent(),
            /2016/,
          );
        }
        await card.press("Enter");
        const dialog = page.getByRole("dialog");
        await dialog.locator("summary").click();
        const season = page.getByTestId("record-season");
        const summary = dialog.locator('div[class*="titleSummary"]');
        assert.equal(await season.inputValue(), "2");
        assert.equal(await page.getByTestId("record-episode").inputValue(), "");
        assert.equal(await summary.locator("img").getAttribute("src"), poster);
        assert.match(await summary.textContent(), /2026/);
        assert.deepEqual(await readRows(page, "logs"), []);
        assert.deepEqual(await readRows(page, "outbox"), []);
        if (change === "clear") await season.selectOption("");
        if (change !== "immediate") {
          api.seasonGate.resolve();
          await season
            .locator('option[value="1"]')
            .waitFor({ state: "attached" });
          if (change === "switch") await season.selectOption("1");
        }
        const number = change === "clear" ? null : change === "switch" ? 1 : 2;
        assert.equal(await season.inputValue(), String(number ?? ""));
        await page.getByTestId("record-status-DONE").click();
        await page.getByTestId("record-save-initial").click();
        await until(() => api.pushes.length, "popular season saved");
        const { logs, titles } = api.pushes[0];
        const { payload } = logs[0];
        assert.equal(logs.length, 1);
        assert.equal(payload.seasonNumber, number);
        assert.equal(
          payload.seasonYear,
          number === 2 ? 2026 : number ? 2016 : null,
        );
        assert.equal(
          payload.seasonPosterUrl,
          number === 2 ? latestSeason.posterUrl : null,
        );
        assert.equal(payload.episodeNumber, null);
        assert.equal(
          payload.replaceSeason,
          change === "switch" || change === "clear" ? true : undefined,
        );
        assert.equal(payload.titleId, titles[0].id);
        for (const [key, value] of Object.entries(series))
          assert.equal(titles[0].payload[key], value);
        assert.ok(!("latestSeason" in titles[0].payload));
        api.seasonGate.resolve();
        await until(
          async () => !(await readRows(page, "outbox")).length,
          "synced",
        );
      },
    );
  }
  await scenario(
    "popular season respects progress and clears the previous episode",
    { account: "restoring" },
    async ({ page, api, events }) => {
      const title = {
        ...titles[1],
        provider: "TMDB",
        name: "Return",
        year: 2016,
      };
      const first = { seasonNumber: 1, name: "First", year: 2016 };
      const next = { seasonNumber: 2, name: "Second", year: 2026 };
      const log = {
        ...makeLog(2, "IN_PROGRESS"),
        seasonNumber: 1,
        seasonYear: 2016,
        episodeNumber: 7,
        note: "Private",
        rating: 4.5,
        spoiler: true,
      };
      api.titles = [title];
      api.logs = [log];
      api.stories = [];
      api.popular = [{ ...title, latestSeason: next }];
      api.seasons = [first, next];
      api.seasonGate = Promise.withResolvers();
      await page.goto(`${base.origin}/en?quick=1`);
      await page.getByTestId("title-search").focus();
      await until(
        async () => (await readRows(page, "logs")).length,
        "progress restored",
      );
      const dialog = page.getByRole("dialog");
      await dialog.getByRole("button", { name: /Return Season 2/ }).click();
      await dialog.locator("summary").click();
      const season = page.getByTestId("record-season");
      const episode = page.getByTestId("record-episode");
      assert.equal(await season.inputValue(), "1");
      assert.equal(await episode.inputValue(), "7");
      await season.selectOption("2");
      api.seasonGate.resolve();
      await season.locator('option[value="1"]').waitFor({ state: "attached" });
      assert.equal(await episode.inputValue(), "");
      await page.getByTestId("record-status-IN_PROGRESS").click();
      await page.getByTestId("record-save-initial").click();
      await page.getByTestId("record-edit-details").waitFor();
      await until(() => api.pushes.length, "season change pushed");
      const { logs, titles: changedTitles } = api.pushes[0];
      assert.deepEqual(changedTitles, []);
      assert.equal(logs[0].id, log.id);
      assert.equal(logs[0].payload.titleId, title.id);
      assert.equal(logs[0].payload.seasonNumber, 2);
      assert.equal(logs[0].payload.episodeNumber, null);
      assert.equal(logs[0].payload.replaceSeason, true);
      assert.equal(events("log_create").length, 0);
      const [history] = await readRows(page, "history");
      assert.equal(history.note, log.note);
      assert.equal(history.spoiler, log.spoiler);
      assert.equal(history.rating, log.rating);
    },
  );

  for (const [locale, width, dark, source] of [
    ["ko", 390, false, "home_preview"],
    ["en", 1440, true, "home_view_all"],
  ]) {
    await scenario(
      `empty ${locale} ${dark ? "dark" : "light"}`,
      { locale, width, dark },
      async ({
        page,
        api,
        home,
        preview,
        activation,
        requests,
        events,
        prefix,
      }) => {
        await home();
        await preview.waitFor();
        await activation.waitFor();
        assert.equal(
          await page
            .locator("html")
            .evaluate((html) => html.classList.contains("dark")),
          dark,
        );
        await until(
          () => requests("/titles/popular").length === 1,
          "activation popular request",
        );
        const rows = preview.getByTestId("home-together-story");
        assert.equal(await rows.count(), 4);
        assert.deepEqual(
          await rows.locator("strong").allTextContents(),
          stories.slice(0, 4).map((story) => story.titleName),
        );
        assert.match(
          await rows.first().innerText(),
          locale === "en" ? /1 comment/ : /댓글 1개/,
        );
        assert.equal(await preview.locator("img").count(), 0);
        assert.doesNotMatch(
          await preview.innerText(),
          /PUBLIC BODY|Home QA story 10/,
        );
        assert.equal(
          api.requests.filter(({ path }) => path.startsWith("/discussions/"))
            .length,
          1,
        );
        await page.screenshot({
          path: join(output, `empty-${locale}.png`),
          fullPage: true,
        });
        const next =
          source === "home_preview"
            ? rows.first()
            : preview.getByRole("link", { name: "View All" });
        await next.focus();
        await next.press("Enter");
        await page.waitForURL(
          `${base.origin}${prefix}/public${source === "home_preview" ? `/${stories[0].id}` : ""}`,
        );
        await until(
          () => events("together_open").length === 1,
          "single Together entry",
        );
        checkAnalytics(events("together_open")[0], {
          source,
          recordState: "empty",
        });
      },
    );
  }

  for (const [locale, width, dark, source] of [
    ["ko", 390, true, "activation_recent_book_discussion"],
    ["en", 1440, false, "activation_popular_book"],
    ["en", 390, true, "search_result"],
  ]) {
    await scenario(
      `first book via ${source} (${locale})`,
      { locale, width, dark },
      async ({ page, api, home, preview, activation, requests, events }) => {
        const ko = locale === "ko";
        const google = "https://books.google.com/books?id=fixture";
        const popular = {
          ...titleFor(15, "book"),
          name: titles[4].name,
          provider: "NAVER",
          providerId: "9780140328721",
          titleId: titles[1].id,
          sourceUrl: google,
          year: 2025,
        };
        // The duplicate is the same discussion edition. A different book
        // with the same name must remain visible in the popular row.
        api.books = [
          { ...titles[4], titleId: titles[4].id },
          popular,
          popularTitle,
        ];
        api.searchTitle = titleFor(21, "book");
        await home();
        await preview.waitFor();
        const bookQuery = () =>
          requests("/titles/popular").filter(({ query }) =>
            query.includes("type=book"),
          );
        assert.deepEqual(bookQuery(), []);
        const tab = page.getByRole("button", {
          name: ko ? "책" : "Book",
          exact: true,
        });
        await tab.focus();
        await tab.press("Enter");
        const recent = page.getByRole("region", {
          name: ko ? "최근 이야기가 오간 책" : "Recently discussed books",
        });
        const top = page.getByRole("region", {
          name: ko ? "요즘 많이 읽는 책" : "Popular books right now",
        });
        await top.waitFor();
        assert.equal(await recent.getByRole("button").count(), 2);
        assert.equal(await top.getByRole("button").count(), 1);
        assert.equal(api.bookLanguage, locale);
        assert.deepEqual(
          bookQuery().map(({ query }) => query),
          ["?type=book&limit=6"],
        );
        assert.equal(requests("/discussions/latest").length, 1);
        assert.equal(await top.getByAltText("Powered by Google").count(), 1);
        assert.equal(
          await top
            .getByRole("link", { name: /Home QA story 5/ })
            .getAttribute("href"),
          google,
        );
        const fifth = recent.getByRole("button", { name: titles[4].name });
        await fifth.press("Enter");
        await page.getByTestId("record-status-DONE").click();
        if (source !== "activation_recent_book_discussion") {
          await page.keyboard.press("Escape");
          await page.getByRole("dialog").waitFor({ state: "hidden" });
          assert.deepEqual(await readRows(page, "logs"), []);
          assert.deepEqual(await readRows(page, "outbox"), []);
          if (source === "search_result") {
            await page
              .getByRole("button", { name: "Find another book" })
              .click();
            await page.getByTestId("title-search").fill(api.searchTitle.name);
            await page.getByTestId("title-search-result").first().click();
            assert.equal(events("activation_search_open").length, 1);
          } else {
            await top.getByRole("button").press("Space");
            await page
              .getByRole("dialog")
              .locator(`a[href="${google}"]`)
              .waitFor();
          }
          await page.getByTestId("record-status-DONE").click();
        }
        await page.getByTestId("record-save-initial").click();
        await activation.waitFor({ state: "hidden" });
        await until(
          () => api.pushes.length && events("first_log_create").length,
          "first book saved",
        );
        assert.equal(api.pushes.length, 1);
        assert.equal(api.pushes[0].logs.length, 1);
        if (source === "search_result") {
          assert.equal(
            api.pushes[0].titles[0].payload.providerId,
            api.searchTitle.providerId,
          );
        } else {
          assert.deepEqual(api.pushes[0].titles, []);
          assert.equal(
            api.pushes[0].logs[0].payload.titleId,
            source === "activation_popular_book"
              ? popular.titleId
              : titles[4].id,
          );
        }
        assert.equal(
          events("activation_content_type_select")[0].properties.contentType,
          "book",
        );
        assert.deepEqual(
          events("first_log_create").map(({ properties }) => [
            properties.titleType,
            properties.source,
          ]),
          [["book", source]],
        );
        assert.equal(events("log_create")[0].properties.source, source);
        assert.equal(events("title_select").at(-1).properties.source, source);
      },
    );
  }

  for (const mode of [
    "legacy",
    "empty",
    "popular only",
    "recent only",
    "delayed",
  ]) {
    await scenario(
      `book activation ${mode}`,
      {},
      async ({ page, api, home, activation, requests }) => {
        const popular = mode === "popular only";
        const recent = mode === "recent only";
        if (!recent) api.stories = [];
        if (mode === "legacy") api.books = [popularTitle];
        if (recent) api.bookStatus = 503;
        if (mode === "delayed") api.bookGate = Promise.withResolvers();
        if (popular || api.bookGate) api.books = [titleFor(15, "book")];
        await home();
        await activation.waitFor();
        await page.getByRole("button", { name: "Book", exact: true }).click();
        await until(
          () =>
            requests("/titles/popular").some(({ query }) =>
              query.includes("type=book"),
            ),
          "book request started",
        );
        if (api.bookGate) {
          await page
            .getByRole("button", { name: "Search title or author" })
            .click();
          await page.getByTestId("title-search").fill(searchTitle.name);
          await page.getByTestId("title-search-result").first().click();
          await page.getByTestId("record-status-DONE").click();
          await page.getByTestId("record-save-initial").click();
          await until(
            () => api.pushes.length,
            "save while popular request is pending",
          );
          api.bookGate.resolve();
          await page.keyboard.press("Escape");
          await page.getByTestId("home-featured").waitFor();
          assert.equal(await activation.count(), 0);
          return;
        }
        await page
          .getByText("Loading popular books…")
          .waitFor({ state: "hidden" });
        assert.equal(
          await page
            .getByRole("heading", { name: "Recently discussed books" })
            .count(),
          Number(recent),
        );
        assert.equal(
          await page
            .getByRole("heading", { name: "Popular books right now" })
            .count(),
          Number(popular),
        );
        assert.equal(
          await page
            .getByRole("button", { name: "Reading", exact: true })
            .count(),
          Number(!recent && !popular),
        );
        await page
          .getByRole("button", {
            name:
              popular || recent
                ? "Find another book"
                : "Search title or author",
          })
          .waitFor();
        await page.getByRole("button", { name: "Video", exact: true }).click();
        await page.getByRole("button", { name: /Home QA story 10/ }).waitFor();
      },
    );
  }

  for (const status of [200, 503]) {
    await scenario(
      `dismissed with public ${status === 200 ? "empty" : "failure"}`,
      {},
      async ({ page, api, home, preview, fallback, activation, requests }) => {
        api.stories = [];
        api.latestGate = Promise.withResolvers();
        api.feedStatus = status;
        await home();
        await activation.waitFor();
        await page.getByRole("button", { name: "Close start panel" }).click();
        await activation.waitFor({ state: "hidden" });
        const response = page.waitForResponse((response) =>
          response.url().includes("/api/discussions/latest"),
        );
        api.latestGate.resolve();
        await response;
        await fallback.waitFor();
        assert.equal(await preview.count(), 0);
        assert.equal(requests("/discussions/latest").length, 1);
        assert.equal(requests("/titles/popular").length, 0);
      },
    );
  }

  await scenario(
    "activation opens an unsaved draft, offline first save and retry",
    { locale: "ko", dark: true },
    async ({
      page,
      context,
      api,
      home,
      preview,
      activation,
      requests,
      prefix,
    }) => {
      await home();
      await page
        .getByRole("button", {
          name: new RegExp(`^${stories[0].titleName} 영화$`),
        })
        .click();
      await page.getByTestId("record-status-WISHLIST").click();
      await activation.waitFor({ state: "hidden" });
      assert.ok(await preview.count());
      assert.deepEqual(await readRows(page, "logs"), []);
      assert.deepEqual(await readRows(page, "outbox"), []);
      api.failedPushes = 1;
      await context.setOffline(true);
      await page.getByTestId("record-save-initial").click();
      const saved = page.getByTestId("home-saved-for-later");
      await saved.waitFor({ state: "attached" });
      assert.equal(await preview.count(), 0);
      assert.equal(
        await readRows(page, "logs").then((rows) => rows[0]?.status),
        "WISHLIST",
      );
      assert.equal((await readRows(page, "outbox")).length, 1);
      assert.equal(api.pushAttempts, 0);
      await page.keyboard.press("Escape");
      await page.getByRole("dialog").waitFor({ state: "hidden" });
      await context.setOffline(false);
      await page
        .locator('[data-testid="home-sync-notice"][data-sync-state="failed"]')
        .waitFor();
      assert.equal((await readRows(page, "outbox")).length, 1);
      await page.getByTestId("home-sync-retry").click();
      await until(
        async () => (await readRows(page, "outbox")).length === 0,
        "retry clears the queue",
      );
      assert.equal(api.pushAttempts, 2);
      assert.equal(api.logs.length, 1);
      await page.screenshot({ path: join(output, "wishlist-ko.png") });
      assert.deepEqual(
        requests("/discussions/latest").map(({ query }) => query),
        ["?limit=6&days=14"],
      );
      assert.equal(requests("/titles/popular").length, 1);
      assert.match(
        await saved.getByRole("link").getAttribute("href"),
        new RegExp(`^${prefix}/title/`),
      );
    },
  );

  for (const status of ["DONE", "IN_PROGRESS"]) {
    await scenario(
      `first ${status} while public and analytics are delayed`,
      {},
      async ({ page, api, home, preview, activation, requests }) => {
        api.latestGate = Promise.withResolvers();
        api.analyticsGate = Promise.withResolvers();
        await home();
        await activation.waitFor();
        await until(
          () => requests("/discussions/latest").length === 1,
          "home public read started",
        );
        await page.getByTestId("home-first-record").click();
        await page.getByTestId("title-search").fill(searchTitle.name);
        await page.getByTestId("title-search-result").first().click();
        await page.getByTestId(`record-status-${status}`).click();
        const latestBeforeSave = requests("/discussions/latest").length;
        await page.getByTestId("record-save-initial").click();
        await page
          .getByTestId(
            status === "DONE" ? "home-featured" : "home-completed-month-empty",
          )
          .waitFor({ state: "attached" });
        await activation.waitFor({ state: "hidden" });
        assert.equal((await readRows(page, "logs"))[0]?.status, status);
        api.latestGate.resolve();
        api.analyticsGate.resolve();
        await until(
          () => api.pushAttempts === 1,
          "local state remains visible as the record begins to sync",
        );
        assert.equal(await preview.count(), 0);
        assert.equal(requests("/discussions/latest").length, latestBeforeSave);
        assert.equal(requests("/titles/popular").length, 0);
      },
    );
  }

  await scenario(
    "restore, ordinary sync, last remote deletion and local reset",
    { account: "restoring", width: 1440 },
    async ({
      page,
      api,
      home,
      preview,
      fallback,
      activation,
      requests,
      events,
      togetherTab,
    }) => {
      api.pullGate = Promise.withResolvers();
      await home();
      await page
        .getByRole("status", { name: "Loading your records" })
        .waitFor();
      await until(
        () => requests("/sync/pull").length === 1,
        "restore request started",
      );
      assert.doesNotMatch(requests("/sync/pull")[0].query, /since=/);
      assert.equal(
        requests("/discussions/latest").length +
          requests("/titles/popular").length,
        0,
      );
      assert.equal(
        (await preview.count()) +
          (await fallback.count()) +
          (await activation.count()),
        0,
      );
      await togetherTab.click();
      await page.waitForURL(`${base.origin}/en/public`);
      assert.equal(events("together_open").length, 0);
      await page
        .getByRole("link", { name: "Home", exact: true })
        .filter({ visible: true })
        .click();
      await page.waitForURL(`${base.origin}/en`);
      api.logs = titles.map((_, i) => makeLog(i + 1, "WISHLIST"));
      api.pullGate.resolve();

      const saved = page.getByTestId("home-saved-for-later");
      await saved.waitFor();
      assert.deepEqual(
        await saved.locator("strong").allTextContents(),
        [6, 5, 4, 3].map((i) => titles[i - 1].name),
      );
      assert.match(
        await saved.innerText(),
        /Want to (watch|read)|Saved for later/i,
      );
      const book = saved.getByRole("link").nth(1);
      await book.locator("img").scrollIntoViewIfNeeded();
      await until(
        () => book.locator("img").evaluate((img) => img.naturalWidth > 0),
        "original book cover loaded",
      );
      assert.equal(
        await book.locator("img").getAttribute("src"),
        titles[4].posterUrl,
      );
      await page.screenshot({ path: join(output, "wishlist-en.png") });
      await book.click();
      await page.waitForURL(`${base.origin}/en/title/${titles[4].id}`);
      await until(
        () => events("home_wishlist_click").length === 1,
        "wishlist click tracked",
      );
      checkAnalytics(events("home_wishlist_click")[0], { titleType: "book" });

      await togetherTab.click();
      await page.waitForURL(`${base.origin}/en/public`);
      await until(
        () => events("together_open").length === 1,
        "existing user tab entry tracked",
      );
      checkAnalytics(events("together_open")[0], {
        source: "tab",
        recordState: "has_records",
      });
      await togetherTab.click();
      assert.equal(events("together_open").length, 1);
      await page
        .getByRole("link", { name: "Home", exact: true })
        .filter({ visible: true })
        .click();
      await saved.waitFor();
      assert.equal(
        requests("/discussions/latest").length +
          requests("/titles/popular").length,
        0,
      );

      api.pullGate = Promise.withResolvers();
      const before = requests("/sync/pull").length;
      await page.evaluate(() => dispatchEvent(new Event("online")));
      await until(
        () => requests("/sync/pull").length > before,
        "ordinary incremental pull started",
      );
      assert.equal(await saved.count(), 1);
      assert.equal(await preview.count(), 0);
      api.logs = api.logs.map((log) => ({
        ...log,
        deletedAt: "2026-12-01T04:00:00Z",
        updatedAt: "2026-12-01T04:00:00Z",
      }));
      api.pullGate.resolve();
      await preview.waitFor();
      assert.equal(await saved.count(), 0);
      assert.equal(await activation.count(), 0);
      assert.equal(requests("/discussions/latest").length, 1);
      assert.equal(requests("/titles/popular").length, 0);

      await page
        .getByRole("link", { name: "My space", exact: true })
        .filter({ visible: true })
        .click();
      await page.waitForURL(`${base.origin}/en/account`);
      await page
        .getByText("Manage records and connection data", { exact: true })
        .click();
      page.once("dialog", (dialog) => dialog.accept());
      await Promise.all([
        page.waitForEvent("domcontentloaded"),
        page
          .getByRole("button", { name: "Reset local data", exact: true })
          .click(),
      ]);
      assert.equal(
        await page.evaluate(() => localStorage.getItem("watchlog.userId")),
        null,
      );
      await page
        .getByRole("link", { name: "Home", exact: true })
        .filter({ visible: true })
        .click();
      await page.waitForURL(`${base.origin}/en`);
      await activation.waitFor();
      await preview.waitFor();
    },
  );
} finally {
  await browser.close();
}
