export const analyticsPeriods = [7, 14, 28, 30, 90, 180];
export const launchPeriods = [14, 28, 30];
export const calendarPeriod = 28;

const dayMs = 86_400_000;
const dateParts = new Intl.DateTimeFormat("en", {
  timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit",
});

/** @param {Date} now */
export function seoulDate(now) {
  const parts = dateParts.formatToParts(now);
  const part = (name) => parts.find(({ type }) => type === name)?.value;
  return `${part("year")}-${part("month")}-${part("day")}`;
}

/** @param {string | null} input @param {string} today */
export function isCompletedEnd(input, today) {
  if (!input || !/^\d{4}-\d{2}-\d{2}$/.test(input) || input > today) return false;
  const timestamp = Date.parse(`${input}T00:00:00Z`);
  return Number.isFinite(timestamp) && new Date(timestamp).toISOString().slice(0, 10) === input;
}

/** @param {string} end @param {number} days */
export function completedWindow(end, days) {
  const boundary = Date.parse(`${end}T00:00:00+09:00`);
  return {
    start: seoulDate(new Date(boundary - days * dayMs)),
    last: seoulDate(new Date(boundary - dayMs)),
    end,
    days,
  };
}

/** @param {string} from @param {string} to */
export function reportedWindow(from, to) {
  const first = Date.parse(from);
  const last = Date.parse(to);
  const days = (last - first) / dayMs;
  if (!Number.isInteger(days) || days < 1) return null;
  const end = seoulDate(new Date(last));
  if (last !== Date.parse(`${end}T00:00:00+09:00`)) return null;
  return completedWindow(end, days);
}

/** @param {{ from: string, to: string }} data @param {string} end @param {number} days */
export function matchesCompletedWindow(data, end, days) {
  const window = reportedWindow(data.from, data.to);
  return window?.end === end && window.days === days;
}
