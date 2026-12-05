import { z } from "zod";

import { CHATGPT_BACKEND_ORIGIN } from "@/lib/chatgpt/config";
import { publicCatalogCoverUrl } from "@/lib/publicCatalogCover";
import type { Occasion, Place } from "@/lib/types";
import { OCCASION_LABELS, PLACE_LABELS, tmdbResize } from "@/lib/utils";

export const timelineTitleType = z.enum(["movie", "series", "book"]);
export const timelineStatus = z.enum(["DONE", "IN_PROGRESS", "WISHLIST"]);
export const timelinePlace = z.enum(Object.keys(PLACE_LABELS) as Place[]);
export const timelineOccasion = z.enum(Object.keys(OCCASION_LABELS) as Occasion[]);

// The projection also strips unknown keys from a misconfigured upstream response.
const basicLog = z.object({
  title: z.object({
    name: z.string().min(1),
    type: timelineTitleType,
    year: z.number().int().nullable(),
    posterUrl: z.string().nullable().transform((value) => {
      const coverUrl = publicCatalogCoverUrl(value);
      return coverUrl ? tmdbResize(coverUrl, "w185") : null;
    }),
  }),
  status: timelineStatus,
  rating: z.literal([1, 3, 5]).nullable(),
  ott: z.string().nullable(),
  watchedAt: z.iso.date(),
  seasonNumber: z.number().int().optional(),
  episodeNumber: z.number().int().optional(),
});

const contextLog = basicLog.extend({
  note: z.string().optional(),
  place: timelinePlace.optional(),
  occasion: timelineOccasion.optional(),
});

const basicLogs = z.array(basicLog);
const contextLogs = z.array(contextLog);
export type ChatGptTimelineLog = z.infer<typeof contextLog>;

export class TimelineRequestError extends Error {
  constructor(readonly status: number, readonly contextConsentRequired = false) {
    super(`ChatGPT timeline request failed with status ${status}`);
  }
}

export async function listLogs({
  token,
  limit,
  titleType,
  sort,
  status,
  ott,
  canReadContext,
  place,
  occasion,
}: {
  token: string;
  limit: number;
  titleType?: z.infer<typeof timelineTitleType>;
  sort?: "history";
  status?: z.infer<typeof timelineStatus>;
  ott?: string;
  canReadContext: boolean;
  place?: Place;
  occasion?: Occasion;
}): Promise<ChatGptTimelineLog[]> {
  const url = new URL("/api/chatgpt/timeline/logs", CHATGPT_BACKEND_ORIGIN);
  url.searchParams.set("limit", String(limit));
  if (titleType) url.searchParams.set("titleType", titleType);
  if (sort) url.searchParams.set("sort", sort);
  if (status) url.searchParams.set("status", status);
  if (ott) url.searchParams.set("ott", ott);
  if (place) url.searchParams.set("place", place);
  if (occasion) url.searchParams.set("occasion", occasion);

  const response = await fetch(url, {
    headers: { Authorization: `Bearer ${token}` },
    cache: "no-store",
    redirect: "error",
  });
  if (!response.ok) {
    const payload = response.status === 403 ? await response.json().catch(() => null) : null;
    throw new TimelineRequestError(response.status, payload?.error === "context_consent_required");
  }
  // Earlier API builds ignored context filters on basic grants and returned unfiltered rows.
  if (!canReadContext && (place || occasion)) throw new TimelineRequestError(403, true);

  return (canReadContext ? contextLogs : basicLogs).parse(await response.json());
}
