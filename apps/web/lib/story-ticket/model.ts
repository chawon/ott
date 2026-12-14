import { z } from "zod";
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

const coverHosts = new Set([
  "image.tmdb.org",
  "books.google.com",
  "books.googleusercontent.com",
  "cover.kakaocdn.net",
  "search1.kakaocdn.net",
  "search2.kakaocdn.net",
  "search3.kakaocdn.net",
  "search4.kakaocdn.net",
  "shopping-phinf.pstatic.net",
  "bookthumb-phinf.pstatic.net",
  "image.yes24.com",
]);
export function ticketCover(value: unknown): string | undefined {
  if (typeof value !== "string") return;
  try {
    const url = new URL(value);
    if (
      url.protocol !== "https:" ||
      !coverHosts.has(url.hostname) ||
      url.port ||
      url.username ||
      url.password
    )
      return;
    url.hash = "";
    return url.href;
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

export async function ticketDraft(
  title: StoryTicket["title"],
): Promise<TitleSearchItem> {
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
    isbn13 || name.normalize("NFKC").trim().toLowerCase(),
    year,
    author,
    publisher,
  ]);
  // A local catalog key derives only from the public work, never from the ticket.
  const hash = await publicTicketHash(catalogIdentity);
  const localIdentity = isbn13 ?? hash ?? catalogIdentity.slice(0, 160);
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
