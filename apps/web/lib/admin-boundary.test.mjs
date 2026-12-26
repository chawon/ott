import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import path from "node:path";
import test from "node:test";
import { fileURLToPath } from "node:url";
import { completedWindow, isCompletedEnd, matchesCompletedWindow, reportedWindow, seoulDate } from "./admin-analytics.mjs";
import { readRetentionQuery, readRetentionResponse, retentionRate } from "./admin-retention.mjs";
import { isFeedbackWorkerNavigation } from "./feedback.ts";

const webRoot = path.resolve(
  path.dirname(fileURLToPath(import.meta.url)),
  "..",
);
const read = (...segments) =>
  readFileSync(path.join(webRoot, ...segments), "utf8");

test("admin root layout excludes product, analytics, and PWA runtime scripts", () => {
  const layout = read("app", "admin", "layout.tsx");
  for (const forbidden of [
    "next/script",
    "gtag",
    "clarity",
    "SyncWorker",
    "serviceWorker",
    "AppHeader",
    "BottomNav",
  ]) {
    assert.doesNotMatch(layout, new RegExp(forbidden, "i"));
  }
  assert.match(layout, /index:\s*false/);
  assert.match(layout, /follow:\s*false/);
});

test("feedback browser code calls the admin BFF without an admin token", () => {
  const consoleSource = read("components", "AdminFeedbackConsole.tsx");
  assert.match(consoleSource, /fetch\(`\/admin\/api\/feedback\$\{path\}`/);
  assert.doesNotMatch(consoleSource, /X-Admin-Token/);
  assert.doesNotMatch(consoleSource, /token:\s*string/);

  const bffSource = read(
    "app",
    "admin",
    "api",
    "feedback",
    "[...path]",
    "route.ts",
  );
  assert.match(bffSource, /verifyCloudflareAccessRequest/);
  assert.match(bffSource, /"X-Admin-Token": adminToken/);
  assert.match(bffSource, /validateAdminMutationRequest\(request\)/);
  assert.match(bffSource, /\/internal\/admin\/feedback\/threads/);
  assert.match(bffSource, /export function PATCH/);
  assert.match(bffSource, /"Cache-Control": "no-store"/);
  assert.match(bffSource, /"Referrer-Policy": "no-referrer"/);
  assert.doesNotMatch(bffSource, /return `\/api\/admin/);
});

test("retired curator UI redirects while its history BFF stays private", () => {
  const page = read("app", "admin", "curated-contents", "page.tsx");
  assert.match(page, /redirect\("\/admin"\)/);
  assert.doesNotMatch(
    read("app", "admin", "layout.tsx"),
    /href="\/admin\/curated-contents"/,
  );

  const bffSource = read(
    "app",
    "admin",
    "api",
    "curated-contents",
    "[[...path]]",
    "route.ts",
  );
  assert.match(bffSource, /verifyCloudflareAccessRequest/);
  assert.match(bffSource, /"X-Admin-Token": adminToken/);
  assert.match(bffSource, /validateAdminMutationRequest\(request\)/);
  assert.match(
    bffSource,
    /privateResponse\("Curator publishing has ended", 410\)/,
  );
  assert.match(bffSource, /\/internal\/admin\/curated-contents/);
  assert.doesNotMatch(bffSource, /return `\/api\/admin/);
});

test("admin server pages use internal backend routes and acquisition contract", () => {
  const analytics = read("app", "admin", "analytics", "page.tsx");
  const overview = read("app", "admin", "page.tsx");
  const report = read("app", "admin", "report", "page.tsx");
  const serverRead = read("lib", "admin-read.ts");

  assert.match(analytics, /\/internal\/admin\/analytics\/overview/);
  assert.match(analytics, /\/internal\/admin\/analytics\/events/);
  assert.match(analytics, /\/internal\/admin\/analytics\/acquisition/);
  assert.match(analytics, /\/internal\/admin\/analytics\/launches/);
  assert.match(analytics, /\/internal\/admin\/analytics\/calendar\?end=/);
  assert.doesNotMatch(analytics, /\/internal\/admin\/analytics\/curated/);
  for (const field of [
    "engagedSessions",
    "firstLogSessions",
    "logCreateSessions",
    "byChannel",
    "bySource",
    "byLandingPath",
    "byCampaign",
    "orphanConversionSessions",
  ]) {
    assert.match(analytics, new RegExp(field));
  }
  assert.match(overview, /\/internal\/admin\/report\/daily\?\$\{new URLSearchParams\(\{ date \}\)\}/);
  assert.match(overview, /\/internal\/admin\/analytics\/migration-status/);
  assert.match(report, /redirect\(adminOverviewHref\(/);
  assert.match(analytics, /adminOverviewHref\(window.last\)/);
  assert.match(serverRead, /import "server-only"/);
  assert.match(serverRead, /"X-Admin-Token": token/);
  assert.match(serverRead, /cache: "no-store"/);
  assert.match(serverRead, /redirect: "error"/);
  assert.doesNotMatch(`${analytics}\n${overview}\n${report}`, /\/api\/admin\/|\/report\/(?:daily|weekly)\/send/);
});

test("completed windows exclude the KST end date and keep calendar at 28 days", () => {
  const end = "2026-12-30";
  assert.deepEqual(completedWindow(end, 14), { start: "2026-12-16", last: "2026-12-29", end, days: 14 });
  assert.deepEqual(completedWindow(end, 28), { start: "2026-12-02", last: "2026-12-29", end, days: 28 });
  assert.equal(seoulDate(new Date("2026-12-29T14:59:59Z")), "2026-12-29");
  assert.equal(seoulDate(new Date("2026-12-29T15:00:00Z")), end);
  assert.equal(isCompletedEnd("2026-12-31", end), false);
  assert.equal(isCompletedEnd("2026-02-29", end), false);
  assert.equal(isCompletedEnd(end, end), true);
});

test("server-reported home coverage changes from 13 to 14 days without changing the common window", () => {
  const from = "2026-12-17T00:00:00+09:00";
  const to = "2026-12-29T15:00:00Z";
  assert.deepEqual(reportedWindow(from, to), {
    start: "2026-12-17", last: "2026-12-29", end: "2026-12-30", days: 13,
  });
  assert.equal(matchesCompletedWindow({ from, to }, "2026-12-30", 14), false);
  assert.equal(matchesCompletedWindow({ from, to: "2026-12-31T00:00:00+09:00" }, "2026-12-31", 14), true);
  assert.equal(reportedWindow(from, "2026-12-30T01:00:00+09:00"), null);
});

test("only inbox document navigations from the worker receive locale-cookie handling", () => {
  const headers = { accept: "text/html", "sec-fetch-dest": "empty", "sec-fetch-mode": "navigate" };
  const request = (route, extra) => new Request(`https://ottline.app${route}`, { headers: { ...headers, ...extra } });
  for (const route of ["/feedback", "/ko/feedback", "/en/feedback"]) {
    assert.equal(isFeedbackWorkerNavigation(request(route)), true);
  }
  assert.equal(isFeedbackWorkerNavigation(request("/ko/feedback?_rsc=fragment")), false);
  assert.equal(isFeedbackWorkerNavigation(request("/ko/feedback", { RSC: "1" })), false);
  assert.equal(isFeedbackWorkerNavigation(request("/ko/feedback", { "Next-Router-Prefetch": "1" })), false);
  assert.equal(isFeedbackWorkerNavigation(request("/ko/feedback", { "sec-fetch-mode": "cors" })), false);
  assert.equal(isFeedbackWorkerNavigation(request("/ko/about")), false);
});

test("legacy admin pages redirect without reading query tokens", () => {
  for (const route of ["analytics", "report", "feedback"]) {
    const source = read("app", "[locale]", "admin", route, "page.tsx");
    assert.match(source, new RegExp(`redirect\\("/admin/${route}"\\)`));
    assert.doesNotMatch(source, /searchParams|token/i);
  }
});

test("retention keeps the global selection and keeps the new endpoint behind the admin BFF", () => {
  const analytics = read("app", "admin", "analytics", "page.tsx");
  assert.match(analytics, /analyticsPeriods\.includes\(requestedDays\) \? requestedDays : 30/);
  assert.match(analytics, /<AdminRetentionBoard\s+days=\{days\}\s+end=\{end\}\s+scope=\{scope\}/);
  assert.equal(analytics.match(/name="scope" value=\{scope\}/g)?.length, 2);
  assert.doesNotMatch(analytics, /\/internal\/admin\/analytics\/retention/);

  const board = read("components", "admin", "AdminRetentionBoard.tsx");
  assert.match(board, /fetch\(`\/admin\/api\/analytics\/retention\?\$\{query\}`/);
  assert.doesNotMatch(board, /X-Admin-Token|ADMIN_ANALYTICS_TOKEN/);

  const route = read("app", "admin", "api", "analytics", "retention", "route.ts");
  assert.match(route, /await verifyCloudflareAccessRequest\(request\)/);
  assert.match(route, /\/internal\/admin\/analytics\/retention\?\$\{query\}/);
  assert.match(route, /"X-Admin-Token": adminToken/);
  assert.match(route, /"Cache-Control": "no-store"/);
  assert.match(route, /"X-Robots-Tag": "noindex, nofollow"/);
  assert.match(route, /"Referrer-Policy": "no-referrer"/);
  assert.doesNotMatch(route, /export (async )?function (POST|PUT|PATCH|DELETE)/);
});

test("retention rejects unsupported selections and passes explicit KST windows", () => {
  const before = new Date("2026-12-25T14:59:59Z");
  const now = new Date("2026-12-25T15:00:00Z");
  const choose = (query, instant = now) => readRetentionQuery(new URLSearchParams(query), instant);
  assert.deepEqual(choose("", before), { days: 28, end: "2026-12-25", scope: "all" });
  assert.deepEqual(choose("days=30"), { days: 30, end: "2026-12-26", scope: "all" });
  for (const days of [7, 14, 28, 30, 90, 180]) {
    assert.deepEqual(choose(`days=${days}&end=2026-12-01&scope=BOOK`), { days, end: "2026-12-01", scope: "book" });
  }
  assert.deepEqual(choose("days=31"), { error: "unsupported_analytics_window" });
  assert.deepEqual(choose("end=2026-12-27"), { error: "invalid_analytics_end" });
  assert.deepEqual(choose("end=2026-11-31"), { error: "invalid_analytics_end" });
  assert.deepEqual(choose("scope=personal"), { error: "unsupported_retention_scope" });
});

test("retention rate keys distinguish zero, empty, waiting and indeterminate", () => {
  const fixtures = [
    { numerator: 0, denominator: 1, rate: 0, availability: "measured" },
    { numerator: 0, denominator: 0, rate: null, availability: "empty" },
    { numerator: null, denominator: 2, rate: null, availability: "not_reached" },
    { numerator: 0, denominator: 0, rate: null, availability: "indeterminate" },
    { numerator: 1, denominator: 2, rate: 50, availability: "measured" },
  ];
  for (const rate of fixtures) assert.deepEqual(retentionRate.parse({ ...rate, memo: "never return me" }), rate);
  for (const rate of [
    { ...fixtures[0], denominator: 0 },
    { ...fixtures[1], rate: 0 },
    { ...fixtures[2], numerator: 0 },
    { ...fixtures[3], rate: 0 },
    { ...fixtures[4], rate: 101 },
  ]) assert.equal(retentionRate.safeParse(rate).success, false);
});

test("retention projection drops unexpected fields and rejects a response for a different range", () => {
  const empty = { numerator: 0, denominator: 0, rate: null, availability: "empty" };
  const selection = { days: 7, end: "2026-12-26", scope: "movie" };
  const from = "2026-12-18T15:00:00Z";
  const to = "2026-12-25T15:00:00Z";
  const fixture = {
    locale: "ko", generatedAt: to, scope: selection.scope, comparisonScope: "all",
    window: { ...selection, from, to },
    months: {
      anchorCompletedMonth: "2026-11", displayedCompletedMonths: ["2026-11"],
      m1EligibleCohortMonths: [], partialMonth: null,
    },
    totalRecordedUsers: 0, totalActiveRecords: 0, settled5PlusUsers: 0,
    medianRecordsPerUser: null, depthBuckets: [],
    recordsByStatus: { DONE: 0, WISHLIST: 0, IN_PROGRESS: 0, indeterminateStatusRecords: 0 },
    connectionSnapshot: {
      registeredAt: to, approvalBefore: to, multiRegisteredDeviceUsers: empty,
      currentAiRegisteredUsers: empty, approvedAiOauthUsers: empty, deviceId: "private",
    },
    firstDayBatch: {
      cohortNewRecorders: 0, buckets: [],
      batchTypeUsers: { withCompleted: 0, wishlistOnly: 0, inProgressWithoutDone: 0, indeterminateBatchTypeUsers: 0 },
    },
    periodBatch: {
      periodCreateUsers: 0, periodCreatedRecords: 0,
      day3PlusUsers: empty, day5PlusUsers: empty, recordsOn3PlusDays: empty,
    },
    monthlySeries: [], steadySummary: { consecutive2MonthsUsers: 0, consecutive3PlusMonthsUsers: 0, steady2Of3MonthsUsers: 0 },
    cohortMatrix: [], batchRetentionComparison: [], completionPacing: [], genreMixComparison: [],
    entryGenreBreakdown: [], limitations: ["retained_records_only"], userId: "private",
  };
  const projected = readRetentionResponse(fixture, selection);
  assert.ok(projected);
  assert.equal("userId" in projected, false);
  assert.equal("deviceId" in projected.connectionSnapshot, false);
  assert.equal("scope" in projected.window, false);
  assert.equal(readRetentionResponse(fixture, { ...selection, scope: "all" }), null);
  assert.equal(readRetentionResponse({ ...fixture, window: { ...fixture.window, from: to } }, selection), null);
  assert.equal(readRetentionResponse({ ...fixture, limitations: ["private"] }, selection), null);
});
