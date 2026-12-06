import { z } from "zod";

import { timelineStatus, timelineTitleType } from "@/lib/chatgpt/backend";
import { CHATGPT_BACKEND_ORIGIN } from "@/lib/chatgpt/config";
import { publicCatalogCoverUrl } from "@/lib/publicCatalogCover";
import type { Occasion, Place } from "@/lib/types";
import { OCCASION_LABELS, PLACE_LABELS, tmdbResize } from "@/lib/utils";

const place = z.enum(Object.keys(PLACE_LABELS) as Place[]);
const occasion = z.enum(Object.keys(OCCASION_LABELS) as Occasion[]);

export const timelineInput = z.strictObject({
  limit: z.number().int().min(1).max(50).default(20),
  type: timelineTitleType.optional(),
  sort: z.literal("history").optional(),
  status: timelineStatus.optional(),
  ott: z.string().trim().min(1).optional(),
  place: place.optional(),
  occasion: occasion.optional(),
});

const timelineLog = z.object({
  title: z.object({
    name: z.string().min(1),
    type: timelineTitleType,
    year: z.number().int().nullable(),
    posterUrl: z.string().nullable().transform((raw) => {
      const cover = publicCatalogCoverUrl(raw);
      return cover && tmdbResize(cover, "w185");
    }),
  }),
  status: timelineStatus,
  rating: z.literal([1, 3, 5]).nullable(),
  ott: z.string().nullable(),
  watchedAt: z.iso.date(),
  seasonNumber: z.number().int().nullish(),
  episodeNumber: z.number().int().nullish(),
  note: z.string().nullish(),
  place: place.nullish(),
  occasion: occasion.nullish(),
});

const timelineResponse = z.object({
  items: z.array(timelineLog),
  emptyReason: z.enum(["empty_timeline", "no_matches"]).nullable(),
}).refine(({ items, emptyReason }) => !!items.length === (emptyReason === null));

export type AiTimelineLog = z.infer<typeof timelineLog>;
export type AiTimelineState = "loaded" | "empty_timeline" | "no_matches" |
  "context_consent_required" | "insufficient_scope" | "invalid_token" | "unavailable";

export async function readAiTimeline(token: string, input: z.infer<typeof timelineInput>) {
  const { type, limit, ...options } = input;
  const url = new URL("/api/ai/timeline/logs", CHATGPT_BACKEND_ORIGIN);
  url.searchParams.set("limit", String(limit));
  if (type) url.searchParams.set("titleType", type);
  for (const [key, value] of Object.entries(options)) {
    if (value) url.searchParams.set(key, value);
  }
  const response = await fetch(url, {
    headers: { Authorization: `Bearer ${token}` },
    cache: "no-store",
    redirect: "error",
  });
  if (response.status === 401) return { state: "invalid_token" } as const;
  if (response.status === 403) {
    const error: unknown = await response.json().catch(() => null);
    const state = error && typeof error === "object" && "error" in error &&
      error.error === "context_consent_required" ? "context_consent_required" : "insufficient_scope";
    return { state } as const;
  }
  if (!response.ok) return { state: "unavailable" } as const;
  const { items, emptyReason } = timelineResponse.parse(await response.json());
  const filtered = type || options.status || options.ott || options.place || options.occasion;
  const state = emptyReason === "empty_timeline" && filtered ? "no_matches" : emptyReason ?? "loaded";
  return { state, items } as const;
}
