import { type CalendarNavigation, calendarSearchParams, localCalendarDate, readCalendarNavigation } from "./timelineCalendar";
import type { WatchLog } from "./types";

const RETURN_POSITION = "watchlog.timelineCalendar.returnPosition";

export function calendarDetailHref(
  log: WatchLog,
  navigation: CalendarNavigation | null,
  source: "calendar" | "recall",
) {
  const params = calendarSearchParams("", navigation);
  params.set("record", log.id);
  params.set("from", source);
  return `/title/${encodeURIComponent(log.title.id)}?${params}${source === "recall" ? "#record-history" : ""}`;
}

export function calendarReturnHref(params: URLSearchParams) {
  if (params.get("view") !== "calendar" || !["calendar", "recall"].includes(params.get("from") ?? "")) return null;
  const calendar = readCalendarNavigation(params, localCalendarDate());
  return `/timeline?${calendarSearchParams("", calendar)}`;
}

export function rememberCalendarReturn(key: string, focusId: string) {
  try {
    const offset = document.getElementById(focusId)?.getBoundingClientRect().top ?? null;
    sessionStorage.setItem(RETURN_POSITION, JSON.stringify({ key, focusId, scrollY: window.scrollY, offset }));
  } catch {
    // The URL still restores the calendar controls.
  }
}

export function getCalendarReturn(key: string): { focusId: string; scrollY: number; offset: number | null } | null {
  try {
    const value = JSON.parse(sessionStorage.getItem(RETURN_POSITION) ?? "null");
    if (value?.key === key && typeof value.focusId === "string" &&
      typeof value.scrollY === "number" && Number.isFinite(value.scrollY)) {
      return {
        focusId: value.focusId,
        scrollY: value.scrollY,
        offset: typeof value.offset === "number" && Number.isFinite(value.offset) ? value.offset : null,
      };
    }
  } catch {
    // Position is optional when browser storage is unavailable.
  }
  return null;
}

export function clearCalendarReturn() {
  try {
    sessionStorage.removeItem(RETURN_POSITION);
  } catch {
    // Position is optional when browser storage is unavailable.
  }
}
