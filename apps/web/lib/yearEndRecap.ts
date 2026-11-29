import { recordDateInputKst } from "./kstDate.mjs";
import type { SeasonalRecapPoster } from "./report";
import type { Occasion, Place, TitleType, WatchLog } from "./types";

export const YEAR_END_RECAP_KEY = "2026-YEAR";
export const YEAR_END_RECAP_VISIBLE_FROM = "2026-12-01T00:00:00+09:00";
export const YEAR_END_RECAP_VISIBLE_UNTIL = "2027-01-11T00:00:00+09:00";
export const RECAP_MEDIA = ["movie", "series", "book"] as const;
const FIRST_DAY = "2026-01-01";
const LAST_DAY = "2026-12-31";
const DAY_MS = 86_400_000;

export type YearEndRecapPeriod = {
  startDate: string;
  endDate: string;
  isJanuary: boolean;
};

export type YearEndRecap = {
  key: typeof YEAR_END_RECAP_KEY;
  startDate: string;
  endDate: string;
  totalLogs: number;
  typeCounts: Record<TitleType, number>;
  topType: string;
  topPlace: Place | "-";
  topOccasion: Occasion | "-";
  doneRatePct: number;
  noteFillPct: number;
  posters: SeasonalRecapPoster[];
};

export function yearEndRecapPeriod(
  now = new Date(),
): YearEndRecapPeriod | null {
  const time = +now;
  if (
    !(
      time >= Date.parse(YEAR_END_RECAP_VISIBLE_FROM) &&
      time < Date.parse(YEAR_END_RECAP_VISIBLE_UNTIL)
    )
  ) {
    return null;
  }
  const today = recordDateInputKst(time);
  const isJanuary = today > LAST_DAY;
  return {
    startDate: FIRST_DAY,
    endDate: isJanuary ? LAST_DAY : today,
    isJanuary,
  };
}

export function nextRecapBoundary(now: Date): number | null {
  const time = +now;
  const start = Date.parse(YEAR_END_RECAP_VISIBLE_FROM);
  const end = Date.parse(YEAR_END_RECAP_VISIBLE_UNTIL);
  if (time < start) return start;
  if (time >= end) return null;
  const midnight = Date.parse(`${recordDateInputKst(time)}T00:00:00+09:00`);
  return Math.min(midnight + DAY_MS, end);
}

export function isYearEndCampaign(search: string): boolean {
  const campaign = new URLSearchParams(search).get("utm_campaign");
  return /^recap_2026_[a-z0-9_]+$/.test(campaign ?? "");
}

export function yearEndShareUrl(locale: string): string {
  const lang = locale === "en" ? "en" : "ko";
  const url = new URL(lang === "en" ? "/en" : "/", "https://ottline.app");
  url.search = new URLSearchParams({
    utm_source: "recap_share",
    utm_medium: "share_card",
    utm_campaign: "recap_2026_card_share",
    utm_content: `${lang}_web_share`,
  }).toString();
  return url.toString();
}

export function yearEndRecordIssue(
  log: WatchLog,
  period: YearEndRecapPeriod,
): "wishlist" | "newYear" | "outsideYear" | null {
  if (log.status === "WISHLIST") return "wishlist";
  const day = recordDateInputKst(log.watchedAt);
  if (period.isJanuary && day > LAST_DAY) return "newYear";
  return day < period.startDate || day > period.endDate ? "outsideYear" : null;
}

function compareCodes(a: string, b: string) {
  return a < b ? -1 : a > b ? 1 : 0;
}

function compareInstants(a: string, b: string) {
  const milliseconds = Date.parse(a) - Date.parse(b);
  if (milliseconds) return milliseconds;
  // Date drops the sub-millisecond precision retained by the API.
  const fraction = (value: string) =>
    (value.match(/T\d\d:\d\d:\d\d\.(\d+)/)?.[1] ?? "").padEnd(9, "0");
  return compareCodes(fraction(a), fraction(b));
}

function comparePreferredRecords(a: WatchLog, b: WatchLog) {
  const ratingA = a.rating ?? 0;
  const ratingB = b.rating ?? 0;
  return (
    Number(b.status === "DONE") - Number(a.status === "DONE") ||
    (ratingB >= 3 ? ratingB : 0) - (ratingA >= 3 ? ratingA : 0) ||
    Date.parse(b.watchedAt) - Date.parse(a.watchedAt)
  );
}

function posterFor(log: WatchLog) {
  return log.seasonPosterUrl?.trim() || log.title.posterUrl?.trim() || null;
}

function topCode<T extends string>(counts: Map<T, number>): T | "-" {
  return (
    [...counts].sort(
      ([a, countA], [b, countB]) => countB - countA || compareCodes(a, b),
    )[0]?.[0] ?? "-"
  );
}

function increment<T>(counts: Map<T, number>, code: T) {
  counts.set(code, (counts.get(code) ?? 0) + 1);
}

export function summarizeYearEndLogs(
  logs: WatchLog[],
  period: YearEndRecapPeriod,
) {
  const titles = new Map<string, WatchLog[]>();
  const types = new Map<TitleType, number>();
  const places = new Map<Place, number>();
  const occasions = new Map<Occasion, number>();
  let totalLogs = 0;
  let done = 0;
  let notes = 0;
  let hasWishlist = false;

  for (const log of logs) {
    if (log.deletedAt) continue;
    const day = recordDateInputKst(log.watchedAt);
    if (day < period.startDate || day > period.endDate) continue;
    if (log.status === "WISHLIST") hasWishlist = true;
    if (log.status !== "DONE" && log.status !== "IN_PROGRESS") continue;
    totalLogs++;
    if (log.status === "DONE") done++;
    if (log.note?.trim()) notes++;
    increment(types, log.title.type);
    if (log.place) increment(places, log.place);
    if (log.occasion) increment(occasions, log.occasion);
    const existing = titles.get(log.title.id);
    if (existing) existing.push(log);
    else titles.set(log.title.id, [log]);
  }

  if (!totalLogs) return { recap: null, hasWishlist };
  const rankedTitles = [...titles.values()].map((records) =>
    records.sort(
      (a, b) =>
        comparePreferredRecords(a, b) ||
        compareCodes(a.id.toLowerCase(), b.id.toLowerCase()),
    ),
  );
  const posters = rankedTitles
    .sort(
      ([a], [b]) =>
        comparePreferredRecords(a, b) ||
        compareCodes(a.title.id.toLowerCase(), b.title.id.toLowerCase()),
    )
    .slice(0, 6)
    .map((records): SeasonalRecapPoster => {
      const best = records[0];
      return {
        titleId: best.title.id,
        title: best.title.name,
        titleType: best.title.type,
        count: records.length,
        posterUrl: records.map(posterFor).find(Boolean) ?? null,
        lastLoggedAt: records.reduce(
          (latest, log) =>
            compareInstants(log.watchedAt, latest) > 0 ? log.watchedAt : latest,
          best.watchedAt,
        ),
      };
    });

  const recap: YearEndRecap = {
    key: YEAR_END_RECAP_KEY,
    startDate: period.startDate,
    endDate: period.endDate,
    totalLogs,
    typeCounts: {
      movie: types.get("movie") ?? 0,
      series: types.get("series") ?? 0,
      book: types.get("book") ?? 0,
    },
    topType: topCode(types),
    topPlace: topCode(places),
    topOccasion: topCode(occasions),
    doneRatePct: Math.round((done / totalLogs) * 1000) / 10,
    noteFillPct: Math.round((notes / totalLogs) * 1000) / 10,
    posters,
  };
  return { recap, hasWishlist };
}

export function buildYearEndRecap(
  logs: WatchLog[],
  now = new Date(),
): YearEndRecap | null {
  const period = yearEndRecapPeriod(now);
  return period ? summarizeYearEndLogs(logs, period).recap : null;
}
