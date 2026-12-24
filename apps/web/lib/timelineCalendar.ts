import { recordDateInput } from "./recordDate";
import type { WatchLog } from "./types";

export type CalendarMedia = "ALL" | "video" | "book";
export type CalendarLoadState = "loading" | "complete" | "offline" | "partial" | "error" | "unconnected";

export type CalendarNavigation = {
  month: string;
  day: string | null;
  media: CalendarMedia;
  wishlist: boolean;
};

const MONTH = /^\d{4}-(0[1-9]|1[0-2])$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;

export function localCalendarDate(date = new Date()) {
  return recordDateInput(date.toISOString());
}

function dateAtNoon(day: string) {
  return new Date(`${day}T12:00:00`);
}

export function isCalendarDay(day: string | null): day is string {
  return !!day &&
    DATE.test(day) &&
    recordDateInput(dateAtNoon(day).toJSON()) === day;
}

export function readCalendarNavigation(
  params: Pick<URLSearchParams, "get">,
  today: string,
): CalendarNavigation {
  const requestedMonth = params.get("month");
  const month = requestedMonth && MONTH.test(requestedMonth)
    ? requestedMonth
    : today.slice(0, 7);
  const day = params.get("day");
  const media = params.get("media");
  return {
    month,
    day: isCalendarDay(day) && day.startsWith(`${month}-`) ? day : null,
    media: media === "video" || media === "book" ? media : "ALL",
    wishlist: params.get("wishlist") === "1",
  };
}

export function calendarSearchParams(
  search: string,
  navigation: CalendarNavigation | null,
) {
  const params = new URLSearchParams(search);
  for (const key of ["view", "month", "day", "media", "wishlist"]) params.delete(key);
  if (!navigation) return params;
  params.set("view", "calendar");
  params.set("month", navigation.month);
  if (navigation.day) params.set("day", navigation.day);
  if (navigation.media !== "ALL") params.set("media", navigation.media);
  if (navigation.wishlist) params.set("wishlist", "1");
  return params;
}

export function shiftCalendarMonth(month: string, offset: number) {
  const date = dateAtNoon(`${month}-01`);
  date.setMonth(date.getMonth() + offset);
  const shifted = localCalendarDate(date).slice(0, 7);
  return MONTH.test(shifted) ? shifted : month;
}

export function shiftCalendarDay(day: string, offset: number) {
  const date = dateAtNoon(day);
  date.setDate(date.getDate() + offset);
  return localCalendarDate(date);
}

export function calendarMonthBounds(month: string) {
  const first = new Date(`${month}-01T00:00:00`);
  const next = new Date(first);
  next.setMonth(first.getMonth() + 1, 1);
  next.setHours(0, 0, 0, 0);
  return { from: first.toISOString(), to: next.toISOString() };
}

export function calendarWeeks(month: string) {
  const start = `${month}-01`;
  const last = dateAtNoon(start);
  const firstWeekday = last.getDay();
  last.setMonth(last.getMonth() + 1, 0);
  const cellCount = Math.ceil((firstWeekday + last.getDate()) / 7) * 7;
  const cells = Array.from({ length: cellCount }, (_, index) => {
    const day = shiftCalendarDay(start, index - firstWeekday);
    return day.slice(0, 7) === month ? day : null;
  });
  return Array.from({ length: cellCount / 7 }, (_, index) => cells.slice(index * 7, index * 7 + 7));
}

export function calendarDayFormatter(locale: string) {
  const formatter = new Intl.DateTimeFormat(locale, {
    weekday: "long",
    year: "numeric",
    month: "long",
    day: "numeric",
  });
  return (day: string) => formatter.format(dateAtNoon(day));
}

export function matchesCalendarFilter(log: WatchLog, media: CalendarMedia, wishlist: boolean) {
  if (log.deletedAt || !log.title?.id) return false;
  if (log.status !== "DONE" && log.status !== "IN_PROGRESS" &&
    !(wishlist && log.status === "WISHLIST")) return false;
  return media === "ALL" || (media === "book" ? log.title.type === "book" : log.title.type !== "book");
}

function compareWatched(a: WatchLog, b: WatchLog) {
  return Date.parse(b.watchedAt) - Date.parse(a.watchedAt) ||
    (a.id < b.id ? -1 : a.id === b.id ? 0 : 1);
}

export function groupCalendarRecords(logs: WatchLog[], month: string) {
  const byDay = new Map<string, WatchLog[]>();
  const seen = new Set<string>();
  for (const log of logs) {
    const day = recordDateInput(log.watchedAt);
    if (!day.startsWith(`${month}-`) || seen.has(log.id)) continue;
    seen.add(log.id);
    const group = byDay.get(day);
    if (group) group.push(log);
    else byDay.set(day, [log]);
  }
  for (const group of byDay.values()) group.sort(compareWatched);
  return byDay;
}

export function calendarDayCover(logs: WatchLog[]) {
  return logs.find((log) => log.status === "DONE" && (log.seasonPosterUrl || log.title.posterUrl)) ?? logs[0];
}
