/**
 * Compare ISO instants at the fractional precision retained by the API.
 * @param {string | undefined} a
 * @param {string | undefined} b
 */
export function compareRecordInstants(a, b) {
  const left = a ? Date.parse(a) : NaN;
  const right = b ? Date.parse(b) : NaN;
  if (!Number.isFinite(left) || !Number.isFinite(right)) {
    return Number(Number.isFinite(left)) - Number(Number.isFinite(right));
  }
  if (left !== right) return left - right;

  const fraction = (value) =>
    (value?.match(/T\d\d:\d\d:\d\d\.(\d+)/)?.[1] ?? "").padEnd(9, "0");
  const leftFraction = fraction(a);
  const rightFraction = fraction(b);
  if (leftFraction === rightFraction) return 0;
  return leftFraction < rightFraction ? -1 : 1;
}
