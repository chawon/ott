/** @param {number | string} value - Timestamp in epoch milliseconds or ISO 8601. */
export function recordDateInputKst(value) {
  const time = typeof value === "number" ? value : Date.parse(value);
  return Number.isFinite(time)
    ? new Date(time + 9 * 3_600_000).toISOString().slice(0, 10)
    : "";
}
