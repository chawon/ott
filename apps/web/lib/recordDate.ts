import { recordDateInputKst } from "./kstDate.mjs";

/** Calendar-date editing must not erase the time/offset of an untouched record. */
export function recordDateInput(value: string | null | undefined): string {
  if (!value) return "";
  if (/^\d{4}-\d{2}-\d{2}$/.test(value)) return value;
  const date = new Date(value);
  if (!Number.isFinite(date.getTime())) return "";
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
}

export function editedRecordDate(
  original: string,
  chosenDate: string,
  timeZone?: "Asia/Seoul",
): string {
  const input = timeZone ? recordDateInputKst : recordDateInput;
  if (!chosenDate || chosenDate === input(original)) return original;
  if (!/^\d{4}-\d{2}-\d{2}$/.test(chosenDate))
    throw new Error("Invalid calendar date");
  const date = new Date(`${chosenDate}T00:00:00${timeZone ? "+09:00" : ""}`);
  if (
    !Number.isFinite(date.getTime()) ||
    input(date.toISOString()) !== chosenDate
  ) {
    throw new Error("Invalid calendar date");
  }
  return date.toISOString();
}

// Server record versions can retain fractions finer than a JavaScript Date.
const zonedTimestamp =
  /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.(\d{1,9}))?(?:Z|[+-]\d{2}:\d{2})$/i;

export function compareRecordVersions(left?: string, right?: string) {
  if (!left || !right) return null;
  const first = zonedTimestamp.exec(left);
  const second = zonedTimestamp.exec(right);
  const epoch = Date.parse(left);
  const previous = Date.parse(right);
  if (!first || !second || !Number.isFinite(epoch) || !Number.isFinite(previous))
    return null;
  if (epoch !== previous) return epoch - previous;
  const submillis = (fraction = "") => Number(fraction.padEnd(9, "0").slice(3));
  return submillis(first[1]) - submillis(second[1]);
}
