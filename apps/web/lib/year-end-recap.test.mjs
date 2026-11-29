import assert from "node:assert/strict";
import test from "node:test";
import { editedRecordDate } from "./recordDate.ts";
import {
  buildYearEndRecap,
  isYearEndCampaign,
  nextRecapBoundary,
  summarizeYearEndLogs,
  yearEndRecapPeriod,
  yearEndRecordIssue,
  yearEndShareUrl,
} from "./yearEndRecap.ts";

const now = (value) => new Date(value);
function record(id, titleId, watchedAt, overrides = {}) {
  return {
    id,
    title: { id: titleId, type: "movie", name: titleId },
    watchedAt,
    createdAt: watchedAt,
    status: "DONE",
    spoiler: false,
    ...overrides,
  };
}

test("uses the same half-open KST visibility and day cutoffs as #195", () => {
  assert.equal(yearEndRecapPeriod(now("2026-11-30T14:59:59.999Z")), null);
  assert.deepEqual(yearEndRecapPeriod(now("2026-11-30T15:00:00Z")), {
    startDate: "2026-01-01",
    endDate: "2026-12-01",
    isJanuary: false,
  });
  assert.equal(
    nextRecapBoundary(now("2026-12-31T14:59:59Z")),
    Date.parse("2026-12-31T15:00:00Z"),
  );
  assert.deepEqual(yearEndRecapPeriod(now("2026-12-31T15:00:00Z")), {
    startDate: "2026-01-01",
    endDate: "2026-12-31",
    isJanuary: true,
  });
  assert.equal(
    yearEndRecapPeriod(now("2027-01-10T14:59:59.999Z")).endDate,
    "2026-12-31",
  );
  assert.equal(yearEndRecapPeriod(now("2027-01-10T15:00:00Z")), null);
});

test("counts eligible full days, keeps no-poster records, and leaves an empty recap nullable", () => {
  const entries = [
    record("before", "old", "2025-12-31T14:59:59.999999Z"),
    record("earliest", "movie", "2025-12-31T15:00:00Z"),
    record("december", "book", "2026-12-01T14:59:59.999999Z", {
      status: "IN_PROGRESS",
      title: { id: "book", type: "book", name: "A Book" },
    }),
    record("tomorrow", "tomorrow", "2026-12-01T15:00:00Z"),
    record("last-day", "last-day", "2026-12-31T14:59:59.999999Z"),
    record("new-year", "new-year", "2026-12-31T15:00:00Z"),
    record("wishlist", "wishlist", "2026-12-01T00:00:00Z", {
      status: "WISHLIST",
    }),
    record("deleted", "deleted", "2026-12-01T00:00:00Z", {
      deletedAt: "2026-12-01T10:00:00Z",
    }),
  ];
  const december = now("2026-11-30T15:00:00Z");
  const dec = buildYearEndRecap(entries, december);
  assert.equal(dec.totalLogs, 2);
  assert.deepEqual(dec.typeCounts, { movie: 1, series: 0, book: 1 });
  assert.equal(dec.topType, "book");
  assert.equal(dec.posters[1].posterUrl, null);
  assert.deepEqual(
    summarizeYearEndLogs([entries[6]], yearEndRecapPeriod(december)),
    {
      recap: null,
      hasWishlist: true,
    },
  );
  assert.equal(
    buildYearEndRecap(entries, now("2027-01-05T00:00:00Z")).totalLogs,
    4,
  );
  assert.equal(buildYearEndRecap(entries, now("2027-01-10T15:00:00Z")), null);
});

test("orders by completion, positive feeling, UTC milliseconds, and deterministic IDs", () => {
  const entries = [
    record("03", "b", "2026-12-10T01:00:00.123999Z", { rating: 3 }),
    record("02", "A", "2026-12-10T01:00:00.123001Z", {
      rating: 3,
      seasonPosterUrl: "/preferred",
    }),
    record("01", "A", "2026-12-10T01:00:00.123000Z", {
      rating: 3,
      seasonPosterUrl: "/record-tie",
    }),
    record("04", "A", "2026-12-10T01:00:00.124000Z", {
      status: "IN_PROGRESS",
      rating: 5,
      seasonPosterUrl: "/not-preferred",
    }),
    record("05", "c", "2026-12-15T01:00:00Z", { rating: 1 }),
    record("06", "d", "2026-12-20T01:00:00Z", {
      status: "IN_PROGRESS",
      rating: 5,
    }),
    ...["E", "F", "G"].map((id) => record(id, id, "2026-02-01T00:00:00Z")),
  ];
  const recap = buildYearEndRecap(entries, now("2026-12-28T00:00:00Z"));
  assert.equal(recap.totalLogs, 9);
  assert.deepEqual(
    recap.posters.map((item) => item.titleId),
    ["A", "b", "c", "E", "F", "G"],
  );
  assert.equal(recap.posters[0].posterUrl, "/record-tie");
  assert.equal(recap.posters[0].count, 3);
  assert.equal(recap.posters[0].lastLoggedAt, entries[3].watchedAt);
  assert.deepEqual(
    buildYearEndRecap(entries.reverse(), now("2026-12-28T00:00:00Z")),
    recap,
  );
});

test("preserves the selected January date and classifies a saved record correctly", () => {
  const date = "2026-12-31T15:01:00Z";
  const period = yearEndRecapPeriod(now(date));
  const selected = editedRecordDate(date, "2026-12-31", "Asia/Seoul");
  assert.equal(selected, "2026-12-30T15:00:00.000Z");
  assert.equal(editedRecordDate(date, "2027-01-01", "Asia/Seoul"), date);
  assert.equal(
    yearEndRecordIssue(record("id", "title", date), period),
    "newYear",
  );
  assert.equal(
    yearEndRecordIssue(record("id", "title", selected), period),
    null,
  );
});

test("recognizes the campaign and shares only the fixed public URL and UTM values", () => {
  const url = new URL(yearEndShareUrl("en"));
  assert.equal(url.origin, "https://ottline.app");
  assert.equal(url.pathname, "/en");
  assert.equal(url.searchParams.get("utm_campaign"), "recap_2026_card_share");
  assert.deepEqual(
    [...url.searchParams.keys()],
    ["utm_source", "utm_medium", "utm_campaign", "utm_content"],
  );
  assert.equal(isYearEndCampaign(url.search), true);
  assert.equal(isYearEndCampaign("?utm_campaign=recap_2026_"), false);
});
