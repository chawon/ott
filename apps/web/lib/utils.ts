import type { Occasion, Place, Status, Title, WatchLog } from "./types";
export function cn(...inputs: Array<string | undefined | null | false>) {
  return inputs.filter(Boolean).join(" ");
}

export function findTitle(titleId: string): Title | undefined {
  return undefined;
}

export function formatDate(iso: string): string {
  const d = new Date(iso);
  return d.toLocaleDateString("en-US", {
    year: "numeric",
    month: "long",
    day: "numeric",
  });
}

export const STATUS_LABELS: Record<Status, string> = {
  DONE: "Watched",
  IN_PROGRESS: "Watching",
  WISHLIST: "Want to watch",
};

export const BOOK_STATUS_LABELS: Record<Status, string> = {
  DONE: "Read",
  IN_PROGRESS: "Reading",
  WISHLIST: "Want to read",
};

export const STATUS_VALUES: Status[] = ["DONE", "IN_PROGRESS", "WISHLIST"];

export const PLACE_LABELS: Record<Place, string> = {
  HOME: "Home",
  THEATER: "Theater",
  TRANSIT: "Transit",
  CAFE: "Cafe",
  OFFICE: "Office",
  LIBRARY: "Library",
  BOOKSTORE: "Bookstore",
  SCHOOL: "School",
  PARK: "Park",
  OUTDOOR: "Outdoor",
  ETC: "Etc",
};

export const VIDEO_PLACE_VALUES: Place[] = [
  "HOME",
  "THEATER",
  "TRANSIT",
  "CAFE",
  "OFFICE",
  "ETC",
];

export const BOOK_PLACE_VALUES: Place[] = [
  "HOME",
  "CAFE",
  "LIBRARY",
  "BOOKSTORE",
  "SCHOOL",
  "PARK",
  "OUTDOOR",
  "TRANSIT",
  "ETC",
];

export const OCCASION_LABELS: Record<Occasion, string> = {
  ALONE: "Alone",
  DATE: "Date",
  FAMILY: "Family",
  FRIENDS: "Friends",
  BREAK: "Break",
  ETC: "Etc",
};

export function statusLabel(
  status: WatchLog["status"],
  titleType?: Title["type"],
  t?: any,
): string {
  if (t) return titleType === "book" ? t("BOOK_" + status) : t(status);
  return titleType === "book"
    ? BOOK_STATUS_LABELS[status]
    : STATUS_LABELS[status];
}

export function placeLabel(place: Place, t?: any): string {
  return t ? t(place) : PLACE_LABELS[place];
}

export function occasionLabel(occasion: Occasion, t?: any): string {
  return t ? t(occasion) : OCCASION_LABELS[occasion];
}

export function statusOptionsForType(type?: Title["type"], t?: any) {
  const labels = type === "book" ? BOOK_STATUS_LABELS : STATUS_LABELS;
  return STATUS_VALUES.map((value) => ({
    value,
    label: t ? (type === "book" ? t("BOOK_" + value) : t(value)) : labels[value],
  }));
}

export function placeOptionsForType(type?: Title["type"], t?: any) {
  const values = type === "book" ? BOOK_PLACE_VALUES : VIDEO_PLACE_VALUES;
  return values.map((value) => ({
    value,
    label: t ? t("placeLabels." + value) : PLACE_LABELS[value],
  }));
}

export function formatNoteInline(note: string): string {
  return note.replace(/\s*\r?\n\s*/g, " ⏎ ");
}

export function safeUUID() {
  if (typeof crypto !== "undefined" && crypto.randomUUID) {
    return crypto.randomUUID();
  }
  // Fallback for non-secure contexts or older environments
  return "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx".replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    const v = c === "x" ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

export function tmdbResize(url: string, size = "w185") {
  if (!url) return url;
  if (url.includes("image.tmdb.org")) {
    return url.replace(/\/w\d+/, `/${size}`);
  }
  return url;
}

const VIDEO_FEELINGS = [
  { value: 5, emoji: "😍", label: "Excellent", message: "ratingBestModern" },
  { value: 3, emoji: "🙂", label: "Worth watching", message: "ratingSosoModern" },
  { value: 1, emoji: "😕", label: "Disappointing", message: "ratingBadModern" },
] as const;

const BOOK_FEELINGS = [
  { value: 5, emoji: "📚", label: "Life-changing", message: "ratingBestBookModern" },
  { value: 3, emoji: "🙂", label: "Not bad", message: "ratingSosoBookModern" },
  { value: 1, emoji: "😕", label: "Disappointing", message: "ratingBadBook" },
] as const;

export type FeelingScore = (typeof VIDEO_FEELINGS)[number]["value"];

export function ratingOptionsForType(type?: Title["type"], t?: any) {
  const options = type === "book" ? BOOK_FEELINGS : VIDEO_FEELINGS;
  return options.map(({ value, label, message }) => ({
    value,
    label: t ? t(message) : label,
  }));
}

export function ratingDisplay(
  rating?: number | null,
  titleType?: Title["type"],
  t?: any,
) {
  if (
    typeof rating !== "number" ||
    !Number.isFinite(rating) ||
    rating <= 0 ||
    rating > 5
  ) {
    return null;
  }
  const options = titleType === "book" ? BOOK_FEELINGS : VIDEO_FEELINGS;
  const bucket = rating >= 4.5 ? 0 : rating >= 3 ? 1 : 2;
  const { value, emoji, label, message } = options[bucket];
  return { value, emoji, label: t ? t(message) : label };
}
