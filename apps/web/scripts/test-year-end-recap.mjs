/** Isolated browser/API fixtures, plus PNGs from the real share-card route. */
import assert from "node:assert/strict";
import { mkdir, writeFile } from "node:fs/promises";
import { join } from "node:path";
import { chromium } from "playwright";
import sharp from "sharp";

const base = new URL(process.env.WEB_RUNTIME_URL ?? "http://127.0.0.1:3000");
assert.ok(["localhost", "127.0.0.1", "[::1]"].includes(base.hostname));
const output = process.env.WEB_RECAP_QA_OUTPUT ?? "/tmp/ottline-year-end-recap";
await mkdir(output, { recursive: true });
const browser = await chromium.launch({
  executablePath: process.env.PLAYWRIGHT_EXECUTABLE_PATH,
  args: ["--no-sandbox"],
});

const fixtureTypes = ["movie", "series", "book"];
const fixtureTitles = [
  "듄: 파트 두",
  "Second season",
  "The Little Prince",
  "Past Lives",
  "A long series",
  "The Garden",
];
const demoCover = process.env.WEB_RECAP_COVER_URL || null;
const title = {
  id: "10000000-0000-4000-8000-000000000001",
  provider: "TMDB",
  providerId: "693134",
  type: "movie",
  name: fixtureTitles[0],
  year: 2024,
  posterUrl: demoCover,
};
const report = {
  totalLogs: 0,
  thisMonthLogs: 0,
  doneRatePct: 0,
  ratingFillPct: 0,
  noteFillPct: 0,
  topType: "-",
  topPlace: "-",
  topOccasion: "-",
  streakDays: 0,
  longestStreakDays: 0,
  lastLoggedAt: null,
  previousWeekLogs: 0,
  monthlyTopGenre: "-",
  monthlyTopGenreCount: 0,
  daysSinceLastLog: 0,
  seasonalRecap: null,
};
const multiple = {
  key: "2026-YEAR",
  startDate: "2026-01-01",
  endDate: "2026-12-31",
  totalLogs: 8,
  typeCounts: { movie: 4, series: 2, book: 2 },
  topType: "movie",
  topPlace: "HOME",
  topOccasion: "ALONE",
  doneRatePct: 75,
  noteFillPct: 13,
  posters: fixtureTitles.map((name, index) => ({
    titleId: `10000000-0000-4000-8000-00000000000${index + 1}`,
    title: name,
    titleType: fixtureTypes[index % fixtureTypes.length],
    posterUrl: index === 0 ? demoCover : null,
    count: index === 0 ? 3 : 1,
    lastLoggedAt: "2026-12-31T14:59:59Z",
  })),
};

async function openFixture({
  locale,
  clock,
  mobile = false,
  guest = false,
  seasonalRecap = null,
  view,
}) {
  const context = await browser.newContext({
    locale: locale === "ko" ? "ko-KR" : "en-US",
    timezoneId: "America/Los_Angeles",
    viewport: mobile
      ? { width: 390, height: 844 }
      : { width: 1440, height: 1000 },
    isMobile: mobile,
    hasTouch: mobile,
    serviceWorkers: "block",
  });
  // Keep the recap browser fixture independent of Clarity's live upload script.
  await context.route("https://www.clarity.ms/tag/**", (route) => route.abort());
  const identity = {
    userId: "30000000-0000-4000-8000-000000000001",
    deviceId: "40000000-0000-4000-8000-000000000001",
    pairingCode: "PRIVATE-QA-CODE",
  };
  await context.addInitScript(
    ({ guest, identity }) => {
      if (!guest) {
        for (const [key, value] of Object.entries(identity))
          localStorage.setItem(`watchlog.${key}`, value);
      }
      window.recapShareCalls = [];
      Object.defineProperty(navigator, "canShare", { value: () => true });
      Object.defineProperty(navigator, "share", {
        value: async ({ files, url }) =>
          window.recapShareCalls.push({
            name: files[0].name,
            type: files[0].type,
            url,
          }),
      });
    },
    { guest, identity },
  );

  const state = {
    offline: false,
    puts: [],
    logs: new Map(),
    queries: [],
    events: [],
    errors: [],
  };
  await context.route("**/api/**", async (route) => {
    const request = route.request();
    const { pathname, searchParams } = new URL(request.url());
    const reply = (json) => route.fulfill({ json });
    if (pathname === "/api/nalytic/me/report") {
      state.queries.push(searchParams.get("recap"));
      return state.offline
        ? route.fulfill({ status: 503, json: { message: "Offline fixture" } })
        : !request.headers()["x-user-id"]
          ? route.fulfill({
              status: 401,
              json: { message: "Unregistered browser" },
            })
          : reply({
              ...report,
              totalLogs: seasonalRecap?.totalLogs ?? state.logs.size,
              seasonalRecap,
            });
    }
    if (pathname === "/api/nalytic/events") {
      state.events.push(request.postDataJSON());
      return route.fulfill({ status: 204 });
    }
    if (pathname === "/api/titles/search")
      return reply([{ ...title, titleId: title.id }]);
    if (pathname === "/api/auth/register") return reply(identity);
    if (pathname === "/api/sync/push") {
      const { changes } = request.postDataJSON();
      for (const entry of changes.logs) {
        state.puts.push(entry);
        state.logs.set(entry.id, {
          ...entry.payload,
          id: entry.id,
          createdAt: entry.updatedAt,
          updatedAt: entry.updatedAt,
        });
      }
      return reply({
        accepted: changes.logs.map(({ id }) => id),
        rejected: [],
      });
    }
    if (pathname === "/api/sync/pull") {
      return reply({
        serverTime: clock.toISOString(),
        changes: {
          logs: [...state.logs.values()],
          titles: state.logs.size ? [title] : [],
        },
      });
    }
    if (
      pathname.startsWith("/api/titles/") &&
      pathname !== "/api/titles/popular"
    ) {
      return reply(title);
    }
    if (pathname.startsWith("/api/auth/") && pathname !== "/api/auth/devices") {
      return reply(null);
    }
    return reply([]);
  });

  try {
    const page = await context.newPage();
    page.on("pageerror", (error) => state.errors.push(error.message));
    await page.clock.setFixedTime(clock);
    await view(page, state);
    assert.deepEqual(state.errors, []);
  } finally {
    await context.close();
  }
}

async function chooseTitle(page, action) {
  await page.getByRole("button", { name: action }).click();
  await page.getByTestId("title-search").fill(title.name);
  await page.getByTestId("title-search-result").first().click();
  assert.equal(
    await page.getByTestId("record-save-initial").isDisabled(),
    true,
  );
}

function pngResponse(page, theme, includeMoment) {
  return page.waitForResponse((response) => {
    const request = response.request();
    if (
      !/\/(ko|en)\/og\/share-card$/.test(new URL(request.url()).pathname) ||
      request.method() !== "POST"
    )
      return false;
    const payload = request.postDataJSON();
    return payload.theme === theme && Boolean(payload.moment) === includeMoment;
  });
}

async function savePreview(page, response, name) {
  assert.equal(response.status(), 200);
  assert.equal(response.headers()["content-type"], "image/png");
  assert.match(response.headers()["cache-control"], /no-store/);
  // Read the same PNG blob the user can see and download.
  const image = page.locator("#year-end-card-preview img");
  const dataUrl = await image.evaluate(async (element) => {
    await element.decode();
    const blob = await fetch(element.currentSrc).then((result) =>
      result.blob(),
    );
    return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(reader.result);
      reader.onerror = () => reject(reader.error);
      reader.readAsDataURL(blob);
    });
  });
  const body = Buffer.from(dataUrl.split(",")[1], "base64");
  const png = await sharp(body).metadata();
  assert.deepEqual([png.width, png.height, png.format], [1080, 1920, "png"]);
  await writeFile(join(output, `${name}.png`), body);
  return body;
}

async function assertSixOpenPostcards(png) {
  const { data, info } = await sharp(png)
    .removeAlpha()
    .raw()
    .toBuffer({ resolveWithObject: true });
  for (const y of [570, 1080]) {
    for (const x of [205, 540, 875]) {
      const index = (info.width * y + x) * info.channels;
      const pixel = data.subarray(index, index + 3).toString("hex");
      assert.notEqual(
        pixel,
        "f3eee4",
        `Postcard cover missing near (${x}, ${y})`,
      );
    }
  }
}

try {
  await openFixture({
    locale: "ko",
    mobile: true,
    guest: true,
    clock: new Date("2026-12-03T00:00:00Z"),
    async view(page, state) {
      await page.goto(
        `${base.origin}/?utm_source=threads&utm_medium=social&utm_campaign=recap_2026_threads`,
      );
      await page.getByRole("link", { name: "연말 결산 보기" }).click();
      await page.waitForURL("**/me/report#seasonal-recap");
      const recap = page.locator("#seasonal-recap");
      await recap
        .getByRole("heading", {
          name: "2026년 기억에 남은 한 편부터 남겨볼까요?",
        })
        .waitFor();
      await chooseTitle(page, "한 편 기록하기");
      await page.getByTestId("record-status-DONE").click();
      const date = page.getByTestId("record-date");
      await date.locator("xpath=ancestor::details/summary").click();
      await page.getByTestId("record-place").selectOption("HOME");
      await page.getByTestId("record-occasion").selectOption("ALONE");
      assert.equal(
        state.puts.length,
        0,
        "Status and moment fields are just a draft",
      );
      const first = page.waitForRequest(
        (request) =>
          request.url().endsWith("/api/nalytic/events") &&
          request.postDataJSON()?.eventName === "first_log_create",
      );
      const film = pngResponse(page, "film", false);
      await page.getByTestId("record-save-initial").click();
      const generated = await film;
      const filmBytes = await savePreview(page, generated, "ko-film-one");
      assert.equal(
        (await first).postDataJSON().properties.utmCampaign,
        "recap_2026_threads",
      );
      assert.equal(
        (await first).postDataJSON().properties.entryPoint,
        "year_end_recap",
      );
      const payload = generated.request().postDataJSON();
      assert.deepEqual(Object.keys(payload), [
        "cardType",
        "recapKind",
        "recapKey",
        "theme",
        "format",
        "totalLogs",
        "typeCounts",
        "posterItems",
      ]);
      assert.deepEqual(Object.keys(payload.posterItems[0]), [
        "title",
        "titleType",
        "posterUrl",
      ]);
      assert.equal(payload.posterItems[0].title, title.name);
      assert.equal((await generated.request().allHeaders()).cookie, undefined);
      assert.equal(
        (await generated.request().allHeaders())["x-device-id"],
        undefined,
      );
      await recap.getByText("1건의 기록", { exact: true }).waitFor();
      await recap
        .getByRole("img", { name: "시네마 필름 스타일의 2026년 공유 카드" })
        .waitFor();
      assert.ok(state.queries.every((value) => value === "2026-YEAR"));

      const postcard = pngResponse(page, "postcard", false);
      await recap
        .getByRole("radio", { name: "시네마 필름" })
        .press("ArrowRight");
      const postcardBytes = await savePreview(
        page,
        await postcard,
        "ko-postcard-one",
      );
      assert.notDeepEqual(postcardBytes, filmBytes);
      const option = recap.getByRole("checkbox", {
        name: "장소·상황 카드에 담기",
      });
      assert.equal(await option.isChecked(), false);
      const optedIn = pngResponse(page, "postcard", true);
      await option.check();
      const withMoment = await optedIn;
      assert.deepEqual(withMoment.request().postDataJSON().moment, {
        place: "HOME",
        occasion: "ALONE",
      });
      assert.notDeepEqual(
        await savePreview(page, withMoment, "ko-postcard-one-moment"),
        postcardBytes,
      );
      await recap
        .getByRole("img", {
          name: "오픈 엽서 & 티켓 스타일의 2026년 공유 카드",
        })
        .waitFor();
      assert.equal(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= innerWidth,
        ),
        true,
      );
      await page.screenshot({
        path: join(output, "ko-mobile-preview.png"),
        fullPage: true,
      });

      const download = page.waitForEvent("download");
      await recap.getByRole("button", { name: "이미지 저장" }).click();
      assert.equal(
        (await download).suggestedFilename(),
        "ottline-2026-recap.png",
      );
      await recap.getByRole("button", { name: "이미지 공유" }).click();
      const [share] = await page.evaluate(() => window.recapShareCalls);
      assert.equal(share.type, "image/png");
      assert.equal(
        new URL(share.url).searchParams.get("utm_campaign"),
        "recap_2026_card_share",
      );
      assert.doesNotMatch(share.url, /PRIVATE-QA|HOME|ALONE|693134/);

      state.offline = true;
      await page.reload();
      await recap
        .getByText("이 기기에 저장된 기록 기준이에요.", { exact: true })
        .waitFor();
      await recap.getByText("1건의 기록", { exact: true }).waitFor();
      const endpoint = "**/ko/og/share-card";
      const unavailable = (route) => route.fulfill({ status: 503 });
      await page.route(endpoint, unavailable);
      await recap.getByRole("button", { name: "공유 카드 미리보기" }).click();
      await recap
        .getByRole("status")
        .filter({ hasText: "인터넷 연결을 확인" })
        .waitFor();
      await page.unroute(endpoint, unavailable);
      const retried = pngResponse(page, "film", false);
      await recap.getByRole("button", { name: "다시 시도" }).click();
      assert.equal((await retried).status(), 200);
    },
  });
  console.log(
    "PASS KO mobile campaign > explicit local save > film/postcard > privacy, download, share and offline fallback",
  );

  await openFixture({
    locale: "en",
    clock: new Date("2026-12-31T15:00:00Z"),
    async view(page) {
      await page.goto(`${base.origin}/en/me/report#seasonal-recap`);
      await chooseTitle(page, "Keep your first title");
      const date = page.getByTestId("record-date");
      assert.equal(await date.isVisible(), true);
      assert.equal(await date.inputValue(), "2027-01-01");
      await page
        .getByText("Check that the watch or read date is in 2026.")
        .waitFor();
      await page.getByTestId("record-status-IN_PROGRESS").click();
      await page.getByTestId("record-save-initial").click();
      await page
        .getByRole("dialog")
        .getByText(/^Saved as a 2027 record/)
        .waitFor();
      assert.equal(await page.locator("#year-end-card-preview").count(), 0);
      await page.getByTestId("record-edit-details").click();
      await date.fill("2026-12-31");
      const corrected = pngResponse(page, "film", false);
      await page.getByTestId("record-save-details").click();
      await savePreview(page, await corrected, "en-film-one");
      await page
        .locator("#seasonal-recap")
        .getByText("1 record", { exact: true })
        .waitFor();
    },
  });
  console.log(
    "PASS EN desktop January KST hint, 2027 save and explicit date correction to a 2026 card",
  );

  await openFixture({
    locale: "en",
    clock: new Date("2027-01-05T00:00:00Z"),
    seasonalRecap: multiple,
    async view(page) {
      await page.goto(`${base.origin}/en/me/report#seasonal-recap`);
      const recap = page.locator("#seasonal-recap");
      await recap.getByText("8 records", { exact: true }).waitFor();
      assert.equal(await recap.getByRole("listitem").count(), 6);
      assert.equal(
        await recap
          .getByText("This recap uses records saved on this device.")
          .count(),
        0,
      );
      const film = pngResponse(page, "film", false);
      await recap.getByRole("button", { name: "Preview share card" }).click();
      await savePreview(page, await film, "en-film-six");
      const postcard = pngResponse(page, "postcard", false);
      await recap.getByRole("radio", { name: "Postcard & ticket" }).check();
      const rendered = await postcard;
      await assertSixOpenPostcards(
        await savePreview(page, rendered, "en-postcard-six"),
      );
      await recap
        .getByRole("img", {
          name: "2026 share card in the Postcard & ticket style",
        })
        .waitFor();
      await page.screenshot({
        path: join(output, "en-desktop-preview.png"),
        fullPage: true,
      });
      const feed = await page.request.post(`${base.origin}/en/og/share-card`, {
        data: { ...rendered.request().postDataJSON(), format: "feed" },
      });
      assert.equal(feed.status(), 200);
      const feedBytes = await feed.body();
      assert.equal((await sharp(feedBytes).metadata()).height, 1350);
      await writeFile(join(output, "en-postcard-six-feed.png"), feedBytes);
      const invalid = await page.request.post(
        `${base.origin}/en/og/share-card`,
        {
          data: { ...rendered.request().postDataJSON(), totalLogs: 0 },
        },
      );
      assert.equal(invalid.status(), 400);
    },
  });
  console.log(
    "PASS EN six-title API contract, no-poster fallbacks, B/C PNG, feed and invalid request",
  );

  await openFixture({
    locale: "en",
    clock: new Date("2027-01-10T15:00:00Z"),
    seasonalRecap: multiple,
    async view(page, state) {
      await page.goto(`${base.origin}/en/me/report#seasonal-recap`);
      await page.getByRole("heading", { level: 1 }).waitFor();
      assert.equal(await page.locator("#seasonal-recap").count(), 0);
      assert.deepEqual(state.queries, [null]);
    },
  });
  console.log("PASS general report and legacy request at Jan 11 00:00 KST");
} finally {
  await browser.close();
}
