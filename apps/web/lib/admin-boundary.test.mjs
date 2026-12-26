import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import path from "node:path";
import test from "node:test";
import { fileURLToPath } from "node:url";
import { completedWindow, isCompletedEnd, matchesCompletedWindow, reportedWindow, seoulDate } from "./admin-analytics.mjs";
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
  const report = read("app", "admin", "report", "page.tsx");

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
  assert.match(report, /\/internal\/admin\/report\/daily/);
  assert.doesNotMatch(`${analytics}\n${report}`, /\/api\/admin\//);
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
