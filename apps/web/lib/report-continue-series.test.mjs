import assert from "node:assert/strict";
import test from "node:test";

import { buildPersonalReport } from "./report.ts";

const now = new Date(2026, 10, 17, 12);
const series = { id: "series", name: "Example Series", type: "series" };

function record(id, daysAgo, overrides = {}) {
  const watchedAt = new Date(2026, 10, 17 - daysAgo, 18).toISOString();
  return {
    id,
    title: series,
    status: "IN_PROGRESS",
    seasonNumber: 1,
    episodeNumber: 3,
    spoiler: false,
    watchedAt,
    createdAt: watchedAt,
    ...overrides,
  };
}

test("latest completed or wishlisted series records mask past progress", () => {
  for (const status of ["DONE", "WISHLIST"]) {
    for (const daysAgo of [1, 4]) {
      const logs = [record("older", 5), record("latest", daysAgo, { status })];
      const report = buildPersonalReport(logs, now);
      assert.equal(report.continueSeriesTitleId, null, status);
      assert.equal(report.continueSeriesTitle, null);
      assert.equal(report.continueSeriesSeasonNumber, null);
      assert.equal(report.continueSeriesEpisodeNumber, null);
      assert.equal(report.totalLogs, logs.length);
    }
  }
});

test("checks the inclusive local-day window after choosing the latest active record", () => {
  assert.equal(
    buildPersonalReport([record("new", 1), record("old", 5)], now)
      .continueSeriesTitleId,
    null,
  );
  for (const daysAgo of [2, 14]) {
    const report = buildPersonalReport([record("boundary", daysAgo)], now);
    assert.equal(report.continueSeriesTitleId, series.id);
    assert.equal(report.continueSeriesEpisodeNumber, 3);
  }
  assert.equal(
    buildPersonalReport([record("expired", 15)], now).continueSeriesTitleId,
    null,
  );
});

test("matches title aliases across the same external identity and keeps other series eligible", () => {
  const canonicalTitle = { ...series, provider: "TMDB", providerId: "42" };
  const temporaryTitle = { ...canonicalTitle, id: "local-copy" };
  const otherSeries = { ...canonicalTitle, id: "other", providerId: "84" };
  const logs = [
    record("old-cache-without-provider", 3),
    record("old-canonical-title", 4, { title: canonicalTitle }),
    record("latest-local-alias", 2, {
      title: temporaryTitle,
      status: "DONE",
    }),
    record("other-series", 14, { title: otherSeries, episodeNumber: 7 }),
  ];
  for (const ordered of [logs, [...logs].reverse()]) {
    const report = buildPersonalReport(ordered, now);
    assert.equal(report.continueSeriesTitleId, otherSeries.id);
    assert.equal(report.continueSeriesEpisodeNumber, 7);
  }
});

test("ignores deleted records and uses title IDs for locally created series", () => {
  const localTitle = { ...series, provider: "LOCAL", providerId: "42" };
  const otherLocalTitle = { ...localTitle, id: "other-local" };
  const report = buildPersonalReport(
    [
      record("active", 6, { title: localTitle }),
      record("deleted", 2, {
        title: localTitle,
        status: "DONE",
        deletedAt: now.toISOString(),
      }),
      record("other", 3, { title: otherLocalTitle, status: "DONE" }),
    ],
    now,
  );
  assert.equal(report.continueSeriesTitleId, localTitle.id);
});

test("uses timestamp precision, creation time, and stable record IDs on ties", () => {
  const timestamp = new Date(2026, 10, 12, 18).toISOString();
  const newerFraction = timestamp.replace(".000Z", ".000001Z");
  const inProgress = record("a", 5, {
    watchedAt: timestamp,
    createdAt: timestamp,
  });
  const completed = record("b", 5, {
    watchedAt: timestamp,
    createdAt: timestamp,
    status: "DONE",
  });
  const pairs = [
    [inProgress, completed],
    [
      { ...inProgress, id: "z" },
      { ...completed, createdAt: newerFraction },
    ],
    [
      { ...inProgress, id: "z", createdAt: newerFraction },
      { ...completed, watchedAt: newerFraction },
    ],
  ];
  for (const [first, second] of pairs) {
    assert.equal(
      buildPersonalReport([first, second], now).continueSeriesTitleId,
      null,
    );
    assert.equal(
      buildPersonalReport([second, first], now).continueSeriesTitleId,
      null,
    );
  }
});
