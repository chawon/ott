import { z } from "zod";

import { CHATGPT_BACKEND_ORIGIN } from "@/lib/chatgpt/config";
import { publicCatalogCoverUrl } from "@/lib/publicCatalogCover";
import { tmdbResize } from "@/lib/utils";

export const timelineTitleType = z.enum(["movie", "series", "book"]);
export const timelineStatus = z.enum(["DONE", "IN_PROGRESS", "WISHLIST"]);

// The projection also strips unknown keys from a misconfigured upstream response.
const chatGptLogs = z.array(
  z.object({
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
  }),
);

export class TimelineRequestError extends Error {
  constructor(readonly status: number) {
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
}: {
  token: string;
  limit: number;
  titleType?: z.infer<typeof timelineTitleType>;
  sort?: "history";
  status?: z.infer<typeof timelineStatus>;
  ott?: string;
}) {
  const url = new URL("/api/chatgpt/timeline/logs", CHATGPT_BACKEND_ORIGIN);
  url.searchParams.set("limit", String(limit));
  if (titleType) url.searchParams.set("titleType", titleType);
  if (sort) url.searchParams.set("sort", sort);
  if (status) url.searchParams.set("status", status);
  if (ott) url.searchParams.set("ott", ott);

  const response = await fetch(url, {
    headers: { Authorization: `Bearer ${token}` },
    cache: "no-store",
    redirect: "error",
  });
  if (!response.ok) throw new TimelineRequestError(response.status);

  return chatGptLogs.parse(await response.json());
}
