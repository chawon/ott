import { sha256 } from "@noble/hashes/sha2.js";
import { z } from "zod";
import { originalBookCoverUrl } from "../bookCover";
import { PERSONA_KEYS } from "../profile";
import type {
  Occasion,
  Place,
  TitleSearchItem,
  UserProfile,
  WatchLog,
} from "../types";
import { ratingDisplay } from "../utils";
import { storyTicketLocale } from "./path.mjs";

export type TicketLocale = "ko" | "en";

export const ticketCode = z.string().regex(/^[A-Za-z0-9_-]{43}$/);
const ticketStatus = z.enum(["DONE", "IN_PROGRESS"]);
const mediaType = z.enum(["movie", "series", "book"]);
const provider = z.enum(["TMDB", "LOCAL", "GOOGLE_BOOKS", "NAVER", "KAKAO"]);
const place = z.enum([
  "HOME",
  "THEATER",
  "TRANSIT",
  "CAFE",
  "OFFICE",
  "LIBRARY",
  "BOOKSTORE",
  "SCHOOL",
  "PARK",
  "OUTDOOR",
  "ETC",
] satisfies Place[]);
const occasion = z.enum([
  "ALONE",
  "DATE",
  "FAMILY",
  "FRIENDS",
  "BREAK",
  "ETC",
] satisfies Occasion[]);

export function ticketCover(value: unknown): string | undefined {
  if (typeof value !== "string" || value.length > 2048) return;
  try {
    // The publisher can still have Kakao's search thumbnail in its record.
    // Keep the same public image addresses as the API snapshot and preview.
    const url = new URL(originalBookCoverUrl(value) ?? value);
    if (
      !["https:", "http:"].includes(url.protocol) ||
      url.port ||
      url.username ||
      url.password
    )
      return;
    const { hostname, pathname, searchParams } = url;
    const address = `https://${hostname}${pathname}`;
    switch (hostname) {
      case "image.tmdb.org":
        return /^\/t\/p\/(?:w[0-9]+|original)\/[A-Za-z0-9_.-]+$/.test(pathname)
          ? address
          : undefined;
      case "t1.daumcdn.net": {
        if (!/^\/lbook\/image\/[0-9]+$/.test(pathname)) return;
        const timestamp = searchParams
          .getAll("timestamp")
          .find((part) => /^[0-9]+$/.test(part));
        return timestamp ? `${address}?timestamp=${timestamp}` : address;
      }
      case "bookthumb-phinf.pstatic.net":
      case "shopping-phinf.pstatic.net":
        return /^\/(?:cover\/|main_)[A-Za-z0-9_./-]+$/.test(pathname)
          ? address
          : undefined;
      case "books.google.com": {
        if (pathname !== "/books/content") return;
        const id = searchParams
          .getAll("id")
          .find((part) => /^[A-Za-z0-9_-]{1,32}$/.test(part));
        return id
          ? `${address}?id=${id}&printsec=frontcover&img=1&zoom=1`
          : undefined;
      }
      default:
        return;
    }
  } catch {
    return;
  }
}

const previewTitle = z.object({
  name: z.string().min(1),
  type: mediaType,
  year: z.number().int().nullish(),
  posterUrl: z.unknown().optional().transform(ticketCover),
});
const ticketTitle = previewTitle.extend({
  provider: z
    .unknown()
    .optional()
    .transform((value) => provider.safeParse(value).data),
  providerId: z.string().min(1).nullish(),
  author: z.string().nullish(),
  publisher: z.string().nullish(),
  isbn13: z
    .string()
    .regex(/^\d{13}$/)
    .nullish()
    .catch(undefined),
});
export const publicTicketPreview = z.object({
  title: previewTitle,
  status: ticketStatus,
  ott: z.string().nullish(),
});
export const ticketSnapshot = publicTicketPreview.extend({
  title: ticketTitle,
  watchedOn: z.iso.date(),
  seasonNumber: z.number().int().nullish(),
  episodeNumber: z.number().int().nullish(),
  rating: z.union([z.literal(1), z.literal(3), z.literal(5)]).nullish(),
  note: z.string().nullish(),
  nickname: z.string().nullish(),
  personaKey: z
    .unknown()
    .optional()
    .transform((value) => z.enum(PERSONA_KEYS).safeParse(value).data),
  place: place.nullish(),
  occasion: occasion.nullish(),
});
export const issuedTicket = z.object({
  code: ticketCode,
  ticket: ticketSnapshot,
});
export const ticketList = z.object({
  items: z.array(
    z.object({
      code: ticketCode,
      issuedAt: z.iso.datetime({ offset: true }),
      title: previewTitle.pick({ name: true, type: true }),
    }),
  ),
  nextCursor: z.string().nullish(),
});

export type TicketPreview = z.infer<typeof publicTicketPreview>;
export type StoryTicket = z.infer<typeof ticketSnapshot>;
export type IssuedTicket = z.infer<typeof issuedTicket>;
export type OwnedTicket = z.infer<typeof ticketList>["items"][number];

export type TicketOptions = {
  includeRating: boolean;
  includeNote: boolean;
  includeProfile: boolean;
  includePlace: boolean;
  includeOccasion: boolean;
};

export const defaultTicketOptions: TicketOptions = {
  includeRating: true,
  includeNote: false,
  includeProfile: false,
  includePlace: false,
  includeOccasion: false,
};

export function ticketPath(locale: TicketLocale, code: string) {
  return `${locale === "en" ? "/en" : ""}/t/${ticketCode.parse(code)}`;
}

export function eligibleForTicket(log: WatchLog) {
  return !log.deletedAt && ticketStatus.safeParse(log.status).success;
}

export function previewTicket(
  log: WatchLog,
  options: TicketOptions,
  profile: UserProfile | null,
) {
  // A date-only KST string matches the server snapshot regardless of device zone.
  const watchedOn = new Intl.DateTimeFormat("sv-SE", {
    timeZone: "Asia/Seoul",
  }).format(new Date(log.watchedAt || log.createdAt));
  return ticketSnapshot.parse({
    title: {
      ...log.title,
      posterUrl: log.seasonPosterUrl ?? log.title.posterUrl,
    },
    status: log.status,
    watchedOn,
    seasonNumber: log.seasonNumber,
    episodeNumber: log.episodeNumber,
    ott: log.ott,
    rating: options.includeRating
      ? ratingDisplay(log.rating, log.title.type)?.value
      : undefined,
    note: options.includeNote ? log.note : undefined,
    nickname: options.includeProfile ? profile?.nickname?.trim() : undefined,
    personaKey: options.includeProfile ? profile?.personaKey : undefined,
    place: options.includePlace ? log.place : undefined,
    occasion: options.includeOccasion ? log.occasion : undefined,
  });
}

export function formatTicketDate(isoDay: string, locale: TicketLocale) {
  return new Intl.DateTimeFormat(locale, {
    dateStyle: "medium",
    timeZone: "UTC",
  }).format(new Date(isoDay));
}

export async function publicTicketHash(value: string) {
  if (!globalThis.crypto?.subtle) return null;
  const digest = await crypto.subtle.digest(
    "SHA-256",
    new TextEncoder().encode(value),
  );
  return Array.from(new Uint8Array(digest), (byte) =>
    byte.toString(16).padStart(2, "0"),
  ).join("");
}

export function ticketDraft(title: StoryTicket["title"]): TitleSearchItem {
  const { name, type, year, posterUrl, author, publisher, isbn13 } = title;
  const publicProvider =
    title.provider !== "LOCAL" ? title.provider : undefined;
  if (publicProvider && title.providerId) {
    return {
      name,
      type,
      year,
      posterUrl,
      author,
      publisher,
      isbn13,
      provider: publicProvider,
      providerId: title.providerId,
    };
  }
  const catalogIdentity = JSON.stringify([
    type,
    name.normalize("NFKC").trim().toLowerCase(),
    year,
    author,
    publisher,
  ]);
  // Base64url fits the full digest under titles.provider_id's 64-character
  // limit. The client-side hash gives the same key on HTTPS and HTTP.
  const localIdentity =
    isbn13 ??
    btoa(
      String.fromCharCode(...sha256(new TextEncoder().encode(catalogIdentity))),
    )
      .replace(/\+/g, "-")
      .replace(/\//g, "_")
      .replace(/=+$/, "");
  return {
    name,
    type,
    year,
    posterUrl,
    author,
    publisher,
    isbn13,
    provider: "LOCAL",
    providerId: `story-${localIdentity}`,
  };
}

export function ticketLocaleFromPath(path: string): TicketLocale {
  return storyTicketLocale(path) === "en" ? "en" : "ko";
}
