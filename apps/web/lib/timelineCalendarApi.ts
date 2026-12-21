import { ApiError, apiForDevice } from "./api";
import type { DeviceIdentity } from "./localStore";
import { recordDateInput } from "./recordDate";
import { calendarMonthBounds, matchesCalendarFilter, type CalendarNavigation } from "./timelineCalendar";
import type { WatchLog } from "./types";

export type CalendarQuery = Pick<CalendarNavigation, "month" | "media" | "wishlist"> & {
  timeZone: string;
};

type CalendarPage = {
  items: WatchLog[];
  from: string;
  to: string;
  asOf: string;
  complete: boolean;
  nextCursor: string | null;
};

export class IncompleteCalendarRead extends Error {}

function staleCursor(error: unknown) {
  return error instanceof ApiError && error.status === 409 &&
    error.message.includes('"cursor_stale"');
}

export async function readCalendarMonth(
  query: CalendarQuery,
  device: DeviceIdentity,
  signal: AbortSignal,
) {
  const { month, media, wishlist, timeZone } = query;
  const params = new URLSearchParams({
    month, timeZone, contentType: media.toLowerCase(), includeWishlist: String(wishlist),
    limit: "50",
  });
  const bounds = calendarMonthBounds(month);
  const items: WatchLog[] = [];
  const ids = new Set<string>();
  const cursors = new Set<string>();
  let asOf: string | null = null;
  let restarted = false;
  while (true) {
    let page: CalendarPage;
    try {
      page = await apiForDevice<CalendarPage>(`/logs/calendar/month?${params}`, device, { signal });
    } catch (error) {
      if (!params.has("cursor")) throw error;
      if (!restarted && staleCursor(error)) {
        restarted = true;
        params.delete("cursor");
        asOf = null;
        items.length = 0;
        ids.clear();
        cursors.clear();
        continue;
      }
      if (error instanceof ApiError && error.status === 401) throw error;
      throw new IncompleteCalendarRead("Calendar pages are incomplete", { cause: error });
    }

    if (!page || !Array.isArray(page.items) || !Number.isFinite(Date.parse(page.asOf)) ||
      Date.parse(page.from) !== Date.parse(bounds.from) || Date.parse(page.to) !== Date.parse(bounds.to) ||
      (asOf !== null && Date.parse(page.asOf) !== Date.parse(asOf))) {
      throw new IncompleteCalendarRead("Invalid calendar page");
    }
    asOf ??= page.asOf;
    for (const item of page.items) {
      if (!item?.id || ids.has(item.id) || !matchesCalendarFilter(item, media, wishlist) ||
        !recordDateInput(item.watchedAt).startsWith(`${month}-`)) {
        throw new IncompleteCalendarRead("Calendar page contains an unexpected record");
      }
      ids.add(item.id);
      items.push(item);
    }
    if (page.complete === true && page.nextCursor === null) return { items, ids, asOf };
    if (page.complete !== false || !page.nextCursor || cursors.has(page.nextCursor)) {
      throw new IncompleteCalendarRead("Calendar page is missing a new cursor");
    }
    cursors.add(page.nextCursor);
    params.set("cursor", page.nextCursor);
  }
}

export type RecallEligibility = "eligible" | "ineligible" | "unknown";
export type RecallWindow = "year" | "six_months" | "month";

export type RecallEvaluation = {
  eligibility: "eligible" | "ineligible";
  evaluationId: string;
  policyVersion: "v1";
  evaluatedAt: string;
  localDate: string;
  weekStart: string;
  candidate: { window?: RecallWindow; record: WatchLog } | null;
};

export async function readRecallEvaluation(
  timeZone: string,
  localDate: string,
  device: DeviceIdentity,
  signal: AbortSignal,
) {
  const params = new URLSearchParams({ timeZone });
  const response = await apiForDevice<RecallEvaluation>(`/logs/calendar/recall?${params}`, device, { signal });
  if (!response?.evaluationId || response.policyVersion !== "v1" ||
    response.localDate !== localDate || !Number.isFinite(Date.parse(response.evaluatedAt))) return null;
  if (response.eligibility === "ineligible" && response.candidate === null) return response;
  const record = response.candidate?.record;
  if (response.eligibility === "eligible" && record?.id && record.title?.id &&
    record.status === "DONE" && !record.deletedAt && !!recordDateInput(record.watchedAt)) return response;
  return null;
}
