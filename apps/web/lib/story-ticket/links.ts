import { googleBooksUrl } from "../googleBooks";
import type { StoryTicket, TicketLocale, TicketPreview } from "./model";

type Search = {
  aliases: readonly string[];
  labels: readonly [string, string];
  url?: string;
  query?: string;
};
const video: Search[] = [
  {
    aliases: ["넷플릭스", "netflix"],
    labels: ["넷플릭스", "Netflix"],
    url: "https://www.netflix.com/search",
    query: "q",
  },
  { aliases: ["티빙", "tving"], labels: ["티빙", "TVING"] },
  {
    aliases: ["쿠팡플레이", "coupangplay"],
    labels: ["쿠팡플레이", "Coupang Play"],
  },
  {
    aliases: ["디즈니+", "디즈니플러스", "disney+", "disneyplus"],
    labels: ["디즈니+", "Disney+"],
  },
  { aliases: ["웨이브", "wavve"], labels: ["웨이브", "Wavve"] },
  {
    aliases: ["왓챠", "watcha"],
    labels: ["왓챠", "WATCHA"],
    url: "https://watcha.com/ko/search",
    query: "query",
  },
  {
    aliases: ["애플tv+", "애플티비", "apple tv+", "appletv+", "appletv"],
    labels: ["Apple TV+", "Apple TV+"],
  },
  {
    aliases: ["프라임비디오", "primevideo", "amazonprimevideo"],
    labels: ["프라임비디오", "Prime Video"],
    url: "https://www.primevideo.com/search",
    query: "phrase",
  },
  { aliases: ["극장", "theater", "cinema"], labels: ["극장", "Theater"] },
];
const kyobo = {
  aliases: ["교보문고", "교보ebook", "kyobo", "kyobobook"],
  labels: ["교보문고", "Kyobo Book Centre"],
  url: "https://search.kyobobook.co.kr/search",
  query: "keyword",
} satisfies Search;
const books: Search[] = [
  kyobo,
  {
    aliases: ["알라딘", "aladin"],
    labels: ["알라딘", "Aladin"],
    url: "https://www.aladin.co.kr/search/wsearchresult.aspx?SearchTarget=Book",
    query: "SearchWord",
  },
  {
    aliases: ["예스24", "yes24", "크레마클럽", "cremaclub"],
    labels: ["예스24", "YES24"],
    url: "https://www.yes24.com/Product/Search?domain=BOOK",
    query: "query",
  },
  {
    aliases: ["googlebooks", "구글북스", "구글도서"],
    labels: ["Google Books", "Google Books"],
  },
  { aliases: ["리디", "ridibooks", "ridi"], labels: ["리디", "RIDI"] },
  {
    aliases: ["밀리의서재", "milli"],
    labels: ["밀리의 서재", "Millie’s Library"],
  },
  { aliases: ["도서관", "library"], labels: ["도서관", "Library"] },
];

function knownPlatform(ticket: TicketPreview) {
  const key = ticket.ott?.trim().toLowerCase().replace(/\s+/g, "");
  const choices = ticket.title.type === "book" ? books : video;
  return choices.find(({ aliases }) => key && aliases.includes(key));
}

export function publicPlatformLabel(
  ticket: TicketPreview,
  locale: TicketLocale,
) {
  return knownPlatform(ticket)?.labels[locale === "ko" ? 0 : 1];
}

type Destination = {
  url: string;
  kind: "direct_detail" | "platform_search" | "info_fallback";
  platform?: string;
};

export function ticketDestination(
  ticket: StoryTicket,
  locale: TicketLocale,
): Destination {
  const { title } = ticket;
  const book = title.type === "book";
  const platform = knownPlatform(ticket);
  const search = platform?.url ? platform : null;
  const query = book
    ? title.isbn13 || [title.name, title.author].filter(Boolean).join(" ")
    : title.name;
  if (search?.url && search.query) {
    const url = new URL(search.url);
    url.searchParams.set(search.query, query);
    return {
      url: url.href,
      kind: "platform_search",
      platform: search.labels[locale === "ko" ? 0 : 1],
    };
  }
  if (book) {
    const direct = googleBooksUrl({
      provider: title.provider,
      providerId: title.providerId ?? undefined,
    });
    if (direct)
      return { url: direct, kind: "direct_detail", platform: "Google Books" };
    if (locale === "ko") {
      const url = new URL(kyobo.url);
      url.searchParams.set(kyobo.query, query);
      return {
        url: url.href,
        kind: "platform_search",
        platform: kyobo.labels[0],
      };
    }
    const url = new URL("https://books.google.com/books");
    url.searchParams.set("q", title.isbn13 ? `isbn:${title.isbn13}` : query);
    return { url: url.href, kind: "platform_search", platform: "Google Books" };
  }
  const typePath = title.type === "series" ? "tv" : "movie";
  const tmdbId =
    title.provider === "TMDB" && /^\d+$/.test(title.providerId ?? "")
      ? title.providerId
      : null;
  const url = new URL(
    tmdbId ? `/${typePath}/${tmdbId}` : `/search/${typePath}`,
    "https://www.themoviedb.org",
  );
  if (!tmdbId) url.searchParams.set("query", query);
  url.searchParams.set("language", locale === "ko" ? "ko-KR" : "en-US");
  return { url: url.href, kind: "info_fallback" };
}
