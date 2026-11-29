import type { PersonalReport } from "./report";
import type { YearEndShareCardPayload } from "./yearEndShare";

export type LogShareCardPayload = {
  cardType?: "log";
  title: string;
  titleType?: "movie" | "series" | "book";
  format?: "story" | "feed";
  note?: string | null;
  statusLabel: string;
  ratingLabel?: string | null;
  ratingValue?: number | null;
  date: string;
  posterUrl?: string | null;
  showProfileSignature?: boolean;
  profileNickname?: string | null;
  profileAvatarUrl?: string | null;
  profilePersonaKey?: string | null;
  watermark: string;
  theme: "default";
};

export type RecapShareCardPayload = {
  cardType: "recap";
  recapKind: "weekly" | "monthly" | "half-year";
  format?: "story" | "feed";
  title: string;
  subtitle: string;
  periodLabel?: string;
  posterItems?: Array<{
    title: string;
    titleType?: string;
    posterUrl?: string | null;
    count?: number;
  }>;
  stats: Array<{ label: string; value: string }>;
  footer: string;
  watermark: string;
  theme: "default";
};

export type ShareCardPayload =
  | LogShareCardPayload
  | RecapShareCardPayload
  | YearEndShareCardPayload;

export type WeeklyRecapShareCopy = {
  title: string;
  subtitle: string;
  weeklyRecordsLabel: string;
  totalRecordsLabel: string;
  streakLabel: string;
};

export function buildWeeklyRecapSharePayload(
  report: PersonalReport,
  copy: WeeklyRecapShareCopy,
): RecapShareCardPayload {
  return {
    cardType: "recap",
    recapKind: "weekly",
    format: "story",
    title: copy.title,
    subtitle: copy.subtitle,
    posterItems: (report.previousWeekPosters ?? []).slice(0, 6).map((item) => ({
      title: item.title,
      titleType: item.titleType,
      posterUrl: item.posterUrl ?? null,
      count: item.count,
    })),
    stats: [
      {
        label: copy.weeklyRecordsLabel,
        value: String(report.previousWeekLogs),
      },
      { label: copy.totalRecordsLabel, value: String(report.totalLogs) },
      { label: copy.streakLabel, value: String(report.streakDays) },
    ],
    footer: "ottline.app",
    watermark: "ottline.app",
    theme: "default",
  };
}

export async function fetchShareCardBlob(
  payload: ShareCardPayload,
  options?: { locale: string; signal?: AbortSignal },
) {
  const res = await fetch(
    options
      ? `/${options.locale === "en" ? "en" : "ko"}/og/share-card`
      : "/og/share-card",
    {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify(payload),
      ...(options && {
        credentials: "omit",
        cache: "no-store",
        signal: options.signal,
      }),
    },
  );
  if (!res.ok) throw new Error("Failed to render share card");
  const image = await res.blob();
  if (options && (image.type !== "image/png" || image.size === 0)) {
    throw new Error("Invalid share card image");
  }
  return image;
}

export async function downloadBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

export async function shareBlob(
  blob: Blob,
  filename: string,
  title: string,
  text?: string,
  url?: string,
) {
  const file = new File([blob], filename, { type: blob.type || "image/png" });
  const canShare =
    typeof navigator !== "undefined" &&
    typeof navigator.canShare === "function" &&
    navigator.canShare({ files: [file] });

  if (canShare && typeof navigator.share === "function") {
    try {
      await navigator.share({ files: [file], title, text, url });
      return true;
    } catch {
      return false;
    }
  }

  return false;
}
