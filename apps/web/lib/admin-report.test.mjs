import assert from "node:assert/strict";
import test from "node:test";

import {
  formatKstSnapshotTime,
  resolveCloudflareVisits,
} from "./admin-report.mjs";
import {
  adminAnalysisHref,
  adminOverviewHref,
  completedReportSelection,
  migrationParticipation,
  migrationStatusSchema,
  readDailyReport,
  readOverviewActivity,
} from "./admin-overview.mjs";

test("uses Cloudflare visits without treating it as unique visitors", () => {
  assert.equal(resolveCloudflareVisits({ visits: 8, uniqueVisitors: 99 }), 8);
  assert.equal(resolveCloudflareVisits({ visits: 0, uniqueVisitors: 99 }), 0);
});

test("keeps compatibility with an API that only has uniqueVisitors", () => {
  assert.equal(resolveCloudflareVisits({ uniqueVisitors: 8 }), 8);
  assert.equal(resolveCloudflareVisits({}), 0);
});

test("formats the report generation time as a KST snapshot", () => {
  assert.equal(
    formatKstSnapshotTime("2026-08-03T05:35:00Z"),
    "2026-08-03 14:35 KST",
  );
  assert.equal(formatKstSnapshotTime("not-a-date"), null);
  assert.equal(formatKstSnapshotTime(undefined), null);
});

test("dated report links preserve the KST day across midnight, month and year boundaries", () => {
  const reopened = new Date("2026-12-30T01:00:00Z");
  for (const [date, end] of [
    ["2026-12-27", "2026-12-28"],
    ["2026-11-30", "2026-12-01"],
    ["2024-02-29", "2024-03-01"],
    ["2025-12-31", "2026-01-01"],
  ]) {
    const selection = completedReportSelection(date, reopened);
    assert.deepEqual(selection, { date, end, latestDate: "2026-12-29", invalid: false });
    assert.equal(adminOverviewHref(date), `/admin?date=${date}`);
    assert.equal(adminAnalysisHref(end, 14), `/admin/analytics?days=14&end=${end}`);
    assert.equal(adminAnalysisHref(end, 28, "record-retention"), `/admin/analytics?days=28&end=${end}#record-retention`);
  }
  assert.equal(completedReportSelection(undefined, new Date("2026-12-29T14:59:59Z")).date, "2026-12-28");
  assert.equal(completedReportSelection(undefined, new Date("2026-12-29T15:00:00Z")).date, "2026-12-29");
});

test("incomplete, malformed and repeated dates do not select an unfinished report", () => {
  const now = new Date("2026-12-30T01:00:00Z");
  for (const input of ["", "2026-12-30", "2026-12-31", "2026-2-01", "2026-02-29", "0000-12-27", ["2026-12-27", "2026-12-28"]]) {
    assert.deepEqual(completedReportSelection(input, now), {
      date: "2026-12-29", latestDate: "2026-12-29", end: "2026-12-30", invalid: true,
    });
  }
  assert.equal(adminOverviewHref("2026-12-27&token=irrelevant"), "/admin?date=2026-12-27%26token%3Dirrelevant");
  assert.equal(adminOverviewHref(["2026-12-27", "2026-12-28"]), "/admin?date=2026-12-27&date=2026-12-28");
  assert.equal(adminOverviewHref(undefined), "/admin");
});

test("daily report uses a dated response and checks the preceding seven complete days", () => {
  const selected = { date: "2026-12-27", end: "2026-12-28" };
  const fixture = {
    date: selected.date,
    generatedAt: "2026-12-30T09:00:00+09:00",
    window: { from: "2026-12-27T00:00:00+09:00", to: "2026-12-28T00:00:00+09:00" },
    previous7Days: {
      from: "2026-12-20T00:00:00+09:00", to: "2026-12-27T00:00:00+09:00",
      average: { qualifiedActors: 3, appOpenSessions: 5, firstLogCreateUsers: 0, logCreateUsers: 2, dbLogCreateCount: 4, loginUsers: 1 },
    },
    feedback: { createdOnDateCount: 0, body: "do not project" },
    currentStatus: { asOf: "2026-12-30T09:00:00+09:00", openFeedbackCount: 3, openFeedbackOver24hCount: 1, apiVersion: "api-synthetic" },
    aiActivity: { mcpReadAccounts: { value: null, availability: "not_collected", reasonCode: "mcp_read_activity_not_collected" } },
  };
  const report = readDailyReport(fixture, selected);
  assert.deepEqual(report?.feedback, { createdOnDateCount: 0 });
  assert.deepEqual(report?.currentStatus, fixture.currentStatus);
  assert.deepEqual(report?.previous7Days, fixture.previous7Days);
  assert.deepEqual(report?.aiActivity, fixture.aiActivity);
  assert.equal(readDailyReport({ ...fixture, date: "2026-12-29" }, selected), null);
  assert.equal(readDailyReport({ ...fixture, window: { ...fixture.window, to: "2026-12-29T00:00:00+09:00" } }, selected), null);
  assert.equal(readDailyReport({ ...fixture, previous7Days: { ...fixture.previous7Days, from: "2026-12-19T00:00:00+09:00" } }, selected)?.previous7Days, undefined);
  assert.equal(readDailyReport({ date: selected.date }, selected)?.date, selected.date);
  assert.equal(readDailyReport({ ...fixture, cloudflare: { error: "unavailable" } }, selected)?.date, selected.date);

  const overview = { days: 7, from: "2026-12-21T00:00:00+09:00", to: "2026-12-28T00:00:00+09:00" };
  assert.deepEqual(readOverviewActivity(overview, selected.end, 7), overview);
  assert.equal(readOverviewActivity(overview, selected.end, 28), null);
  assert.equal(readOverviewActivity(overview, "2026-12-29", 7), null);
});

test("migration distinguishes no eligible accounts from measured zero percent", () => {
  const fixture = { totalActiveUsers: 0, migratedUsers: 0, notMigratedUsers: 0, migrationRate: 0, recentMigrations: [] };
  assert.equal(migrationParticipation(migrationStatusSchema.parse(fixture)), null);
  assert.equal(migrationParticipation(migrationStatusSchema.parse({ ...fixture, totalActiveUsers: 1, notMigratedUsers: 1 })), 0);
  const finished = {
    ...fixture, totalActiveUsers: 1, migratedUsers: 1, migrationRate: 100,
    generatedAt: "2026-12-30T09:00:00+09:00", recentMigrations: [{ date: "2026-12-27", count: 2 }],
  };
  assert.equal(migrationParticipation(migrationStatusSchema.parse(finished)), 100);
  assert.equal(migrationStatusSchema.parse(finished).recentMigrations[0].count, 2);
  assert.equal(migrationStatusSchema.safeParse({ ...finished, migrationRate: 200 }).success, false);
});
