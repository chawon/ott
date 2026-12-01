import { compareRecordInstants } from "./recordInstant.mjs";
import type { WatchLog } from "./types";
import type { YearEndRecap } from "./yearEndRecap";

type CounterMap = Record<string, number>;

const H1_RECAP_VISIBLE_START_AT = new Date(
  "2026-07-01T00:00:00+09:00",
).getTime();
const H1_RECAP_VISIBLE_END_AT = new Date("2026-08-01T00:00:00+09:00").getTime();

export function isH1RecapVisible(now = new Date()): boolean {
  const time = now.getTime();
  return time >= H1_RECAP_VISIBLE_START_AT && time < H1_RECAP_VISIBLE_END_AT;
}

export type SeasonalRecapPoster = {
  titleId: string;
  title: string;
  titleType: string;
  posterUrl?: string | null;
  count: number;
  lastLoggedAt: string | null;
};

export type SeasonalRecap = {
  key: "2026-H1";
  startDate: string;
  endDate: string;
  totalLogs: number;
  topType: string;
  topPlace: string;
  topOccasion: string;
  doneRatePct: number;
  noteFillPct: number;
  posters: SeasonalRecapPoster[];
};

export type PersonalReport = {
  totalLogs: number;
  thisMonthLogs: number;
  doneRatePct: number;
  ratingFillPct: number;
  noteFillPct: number;
  topType: string;
  topPlace: string;
  topOccasion: string;
  streakDays: number;
  longestStreakDays: number;
  lastLoggedAt: string | null;
  previousWeekLogs: number;
  previousWeekPosters?: SeasonalRecapPoster[];
  monthlyTopGenre: string;
  monthlyTopGenreCount: number;
  daysSinceLastLog: number;
  continueSeriesTitleId: string | null;
  continueSeriesTitle: string | null;
  continueSeriesSeasonNumber: number | null;
  continueSeriesEpisodeNumber: number | null;
  seasonalRecap?: SeasonalRecap | YearEndRecap | null;
};

function pct(numerator: number, denominator: number): number {
  if (!denominator) return 0;
  return Math.round((numerator / denominator) * 1000) / 10;
}

function maxEntry(counter: CounterMap): string {
  const entries = Object.entries(counter);
  if (!entries.length) return "-";
  entries.sort((a, b) => b[1] - a[1]);
  return entries[0][0];
}

function dayKey(iso: string): string {
  const d = new Date(iso);
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${y}-${m}-${day}`;
}

function localDate(iso: string): Date {
  const d = new Date(iso);
  return new Date(d.getFullYear(), d.getMonth(), d.getDate());
}

function daysBetween(from: Date, to: Date): number {
  const start = new Date(from.getFullYear(), from.getMonth(), from.getDate());
  const end = new Date(to.getFullYear(), to.getMonth(), to.getDate());
  return Math.max(0, Math.round((end.getTime() - start.getTime()) / 86400000));
}

function isNewerSeriesLog(log: WatchLog, current: WatchLog): boolean {
  const watchedOrder = compareRecordInstants(log.watchedAt, current.watchedAt);
  if (watchedOrder !== 0) return watchedOrder > 0;
  const createdOrder = compareRecordInstants(log.createdAt, current.createdAt);
  if (createdOrder !== 0) return createdOrder > 0;
  return log.id.toLowerCase() > current.id.toLowerCase();
}

function findContinueSeries(logs: WatchLog[], today: Date): WatchLog | null {
  const latestByTitleId = new Map<string, WatchLog>();
  const aliasesByTitleId = new Map<string, { key: string; log: WatchLog }>();
  for (const log of logs) {
    if (
      log.deletedAt ||
      log.title?.type !== "series" ||
      !Number.isFinite(Date.parse(log.watchedAt))
    ) {
      continue;
    }
    const { id, provider, providerId } = log.title;
    const latest = latestByTitleId.get(id);
    if (!latest || isNewerSeriesLog(log, latest)) latestByTitleId.set(id, log);

    if (!provider || provider === "LOCAL" || !providerId?.trim()) continue;
    const alias = aliasesByTitleId.get(id);
    if (!alias || isNewerSeriesLog(log, alias.log)) {
      aliasesByTitleId.set(id, {
        key: `provider:${provider}:${providerId}`,
        log,
      });
    }
  }

  const latestBySeries = new Map<string, WatchLog>();
  for (const [id, log] of latestByTitleId) {
    // Local cache snapshots may omit provider metadata for the same title ID.
    const key = aliasesByTitleId.get(id)?.key ?? `title:${id}`;
    const latest = latestBySeries.get(key);
    if (!latest || isNewerSeriesLog(log, latest)) latestBySeries.set(key, log);
  }

  let candidate: WatchLog | null = null;
  for (const log of latestBySeries.values()) {
    if (log.status !== "IN_PROGRESS") continue;
    const daysAgo = daysBetween(localDate(log.watchedAt), today);
    if (daysAgo < 2 || daysAgo > 14) continue;
    if (!candidate || isNewerSeriesLog(log, candidate)) candidate = log;
  }
  return candidate;
}

function weekMonday(date: Date): Date {
  const d = new Date(date.getFullYear(), date.getMonth(), date.getDate());
  const day = d.getDay() || 7;
  d.setDate(d.getDate() - day + 1);
  return d;
}

function firstNonEmpty<T>(...values: Array<T | null | undefined>): T | null {
  for (const value of values) {
    if (typeof value === "string") {
      if (value.trim().length > 0) return value as T;
      continue;
    }
    if (value !== null && typeof value !== "undefined") return value;
  }
  return null;
}

type PosterAccumulator = {
  titleId: string;
  title: string;
  titleType: string;
  posterUrl: string | null;
  count: number;
  lastLoggedAt: string | null;
  bestRating: number | null;
  ratedCount: number;
};

function accumulatePoster(
  posterMap: Map<string, PosterAccumulator>,
  log: WatchLog,
) {
  const titleId = log.title?.id;
  if (!titleId) return;
  const watchedAt = new Date(log.watchedAt);
  const posterUrl = firstNonEmpty(log.seasonPosterUrl, log.title?.posterUrl);
  const rating = typeof log.rating === "number" ? log.rating : null;
  const existing = posterMap.get(titleId);
  if (existing) {
    existing.count += 1;
    if (!existing.posterUrl && posterUrl) existing.posterUrl = posterUrl;
    if (rating !== null) {
      existing.ratedCount += 1;
      existing.bestRating =
        existing.bestRating === null
          ? rating
          : Math.max(existing.bestRating, rating);
    }
    if (
      !existing.lastLoggedAt ||
      new Date(existing.lastLoggedAt).getTime() < watchedAt.getTime()
    ) {
      existing.lastLoggedAt = log.watchedAt;
    }
    return;
  }

  posterMap.set(titleId, {
    titleId,
    title: log.title?.name ?? "",
    titleType: log.title?.type ?? "unknown",
    posterUrl,
    count: 1,
    lastLoggedAt: log.watchedAt,
    bestRating: rating,
    ratedCount: rating === null ? 0 : 1,
  });
}

function topPosters(
  posterMap: Map<string, PosterAccumulator>,
): SeasonalRecapPoster[] {
  return Array.from(posterMap.values())
    .sort((a, b) => {
      const posterCompare =
        Number(Boolean(b.posterUrl)) - Number(Boolean(a.posterUrl));
      if (posterCompare !== 0) return posterCompare;
      const ratingPresenceCompare =
        Number(b.bestRating !== null) - Number(a.bestRating !== null);
      if (ratingPresenceCompare !== 0) return ratingPresenceCompare;
      if (a.bestRating !== null && b.bestRating !== null) {
        const ratingCompare = b.bestRating - a.bestRating;
        if (ratingCompare !== 0) return ratingCompare;
        const ratedCountCompare = b.ratedCount - a.ratedCount;
        if (ratedCountCompare !== 0) return ratedCountCompare;
      }
      const countCompare = b.count - a.count;
      if (countCompare !== 0) return countCompare;
      return (
        new Date(b.lastLoggedAt ?? 0).getTime() -
        new Date(a.lastLoggedAt ?? 0).getTime()
      );
    })
    .slice(0, 6)
    .map(
      ({ bestRating: _bestRating, ratedCount: _ratedCount, ...item }) => item,
    );
}

function calcStreak(
  days: string[],
  today = new Date(),
): { current: number; longest: number } {
  if (!days.length) return { current: 0, longest: 0 };
  const sortedUnique = Array.from(new Set(days)).sort();

  let longest = 1;
  let run = 1;
  for (let i = 1; i < sortedUnique.length; i += 1) {
    const prev = new Date(`${sortedUnique[i - 1]}T00:00:00`);
    const curr = new Date(`${sortedUnique[i]}T00:00:00`);
    const diff = Math.round((curr.getTime() - prev.getTime()) / 86400000);
    if (diff === 1) {
      run += 1;
      if (run > longest) longest = run;
    } else {
      run = 1;
    }
  }

  let current = 0;
  const todayKey = dayKey(today.toISOString());
  const yesterday = new Date(today);
  yesterday.setDate(yesterday.getDate() - 1);
  const yesterdayKey = dayKey(yesterday.toISOString());

  const activeStartKey = sortedUnique.includes(todayKey)
    ? todayKey
    : sortedUnique.includes(yesterdayKey)
      ? yesterdayKey
      : null;
  if (!activeStartKey) return { current: 0, longest };

  current = 1;
  const cursor = new Date(`${activeStartKey}T00:00:00`);
  while (true) {
    cursor.setDate(cursor.getDate() - 1);
    const key = dayKey(cursor.toISOString());
    if (!sortedUnique.includes(key)) break;
    current += 1;
  }
  return { current, longest };
}

export function buildPersonalReport(
  logs: WatchLog[],
  now = new Date(),
): PersonalReport {
  if (!logs.length) {
    return {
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
      previousWeekPosters: [],
      monthlyTopGenre: "-",
      monthlyTopGenreCount: 0,
      daysSinceLastLog: 0,
      continueSeriesTitleId: null,
      continueSeriesTitle: null,
      continueSeriesSeasonNumber: null,
      continueSeriesEpisodeNumber: null,
      seasonalRecap: null,
    };
  }

  const currentYear = now.getFullYear();
  const currentMonth = now.getMonth();
  const today = localDate(now.toISOString());
  const thisMonday = weekMonday(today);
  const previousMonday = new Date(thisMonday);
  previousMonday.setDate(previousMonday.getDate() - 7);
  let thisMonthLogs = 0;
  let previousWeekLogs = 0;
  const previousWeekPosterMap = new Map<string, PosterAccumulator>();
  let doneCount = 0;
  let ratingCount = 0;
  let noteCount = 0;
  let lastLoggedAt = logs[0].watchedAt;
  const types: CounterMap = {};
  const places: CounterMap = {};
  const occasions: CounterMap = {};
  const monthlyGenres: CounterMap = {};
  const days: string[] = [];

  for (const log of logs) {
    const watchedDate = new Date(log.watchedAt);
    const watchedDay = localDate(log.watchedAt);
    if (
      watchedDate.getFullYear() === currentYear &&
      watchedDate.getMonth() === currentMonth
    ) {
      thisMonthLogs += 1;
      for (const genre of log.title?.genres ?? []) {
        if (genre?.trim())
          monthlyGenres[genre] = (monthlyGenres[genre] ?? 0) + 1;
      }
    }
    if (watchedDay >= previousMonday && watchedDay < thisMonday) {
      previousWeekLogs += 1;
      accumulatePoster(previousWeekPosterMap, log);
    }
    if (log.status === "DONE") doneCount += 1;
    if (typeof log.rating === "number") ratingCount += 1;
    if (typeof log.note === "string" && log.note.trim().length > 0)
      noteCount += 1;

    const typeKey = log.title?.type ?? "unknown";
    types[typeKey] = (types[typeKey] ?? 0) + 1;
    if (log.place) places[log.place] = (places[log.place] ?? 0) + 1;
    if (log.occasion)
      occasions[log.occasion] = (occasions[log.occasion] ?? 0) + 1;

    days.push(dayKey(log.watchedAt));
    if (new Date(lastLoggedAt).getTime() < watchedDate.getTime()) {
      lastLoggedAt = log.watchedAt;
    }
  }

  const continueSeries = findContinueSeries(logs, today);
  const streak = calcStreak(days, now);
  const monthlyTopGenre = maxEntry(monthlyGenres);

  return {
    totalLogs: logs.length,
    thisMonthLogs,
    doneRatePct: pct(doneCount, logs.length),
    ratingFillPct: pct(ratingCount, logs.length),
    noteFillPct: pct(noteCount, logs.length),
    topType: maxEntry(types),
    topPlace: maxEntry(places),
    topOccasion: maxEntry(occasions),
    streakDays: streak.current,
    longestStreakDays: streak.longest,
    lastLoggedAt,
    previousWeekLogs,
    previousWeekPosters: topPosters(previousWeekPosterMap),
    monthlyTopGenre,
    monthlyTopGenreCount:
      monthlyTopGenre === "-" ? 0 : (monthlyGenres[monthlyTopGenre] ?? 0),
    daysSinceLastLog: daysBetween(localDate(lastLoggedAt), today),
    continueSeriesTitleId: continueSeries?.title.id ?? null,
    continueSeriesTitle: continueSeries?.title.name ?? null,
    continueSeriesSeasonNumber: continueSeries?.seasonNumber ?? null,
    continueSeriesEpisodeNumber: continueSeries?.episodeNumber ?? null,
    seasonalRecap: buildSeasonalRecap(logs, now),
  };
}

export function buildSeasonalRecap(
  logs: WatchLog[],
  now = new Date(),
): SeasonalRecap | null {
  if (!isH1RecapVisible(now)) return null;

  const start = new Date("2026-01-01T00:00:00+09:00");
  const endExclusive = new Date("2026-07-01T00:00:00+09:00");
  let totalLogs = 0;
  let doneCount = 0;
  let noteCount = 0;
  const types: CounterMap = {};
  const places: CounterMap = {};
  const occasions: CounterMap = {};
  const posterMap = new Map<string, PosterAccumulator>();

  for (const log of logs) {
    const watchedAt = new Date(log.watchedAt);
    if (watchedAt < start || watchedAt >= endExclusive) continue;

    totalLogs += 1;
    if (log.status === "DONE") doneCount += 1;
    if (typeof log.note === "string" && log.note.trim().length > 0)
      noteCount += 1;

    const typeKey = log.title?.type ?? "unknown";
    types[typeKey] = (types[typeKey] ?? 0) + 1;
    if (log.place) places[log.place] = (places[log.place] ?? 0) + 1;
    if (log.occasion)
      occasions[log.occasion] = (occasions[log.occasion] ?? 0) + 1;

    accumulatePoster(posterMap, log);
  }

  if (totalLogs === 0) return null;

  const posters = topPosters(posterMap);

  return {
    key: "2026-H1",
    startDate: "2026-01-01",
    endDate: "2026-06-30",
    totalLogs,
    topType: maxEntry(types),
    topPlace: maxEntry(places),
    topOccasion: maxEntry(occasions),
    doneRatePct: pct(doneCount, totalLogs),
    noteFillPct: pct(noteCount, totalLogs),
    posters,
  };
}
