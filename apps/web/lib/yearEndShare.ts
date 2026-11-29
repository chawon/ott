import { originalBookCoverUrl } from "./bookCover";
import type { Occasion, Place, TitleType } from "./types";
import { OCCASION_LABELS, PLACE_LABELS } from "./utils";
import { YEAR_END_RECAP_KEY, type YearEndRecap } from "./yearEndRecap";

export type YearEndStyle = "film" | "postcard";

export type YearEndShareCardPayload = {
  cardType: "recap";
  recapKind: "year-end";
  recapKey: typeof YEAR_END_RECAP_KEY;
  theme: YearEndStyle;
  format?: "story" | "feed";
  totalLogs: number;
  typeCounts: Record<TitleType, number>;
  posterItems: {
    title: string;
    titleType: TitleType;
    posterUrl?: string | null;
  }[];
  moment?: { place?: Place; occasion?: Occasion };
};

export function recapMoment(
  recap: YearEndRecap,
): YearEndShareCardPayload["moment"] {
  const { topPlace, topOccasion } = recap;
  const place =
    topPlace !== "-" && Object.hasOwn(PLACE_LABELS, topPlace)
      ? topPlace
      : undefined;
  const occasion =
    topOccasion !== "-" && Object.hasOwn(OCCASION_LABELS, topOccasion)
      ? topOccasion
      : undefined;
  if (!place && !occasion) return undefined;
  return {
    ...(place ? { place } : {}),
    ...(occasion ? { occasion } : {}),
  };
}

export function buildYearEndSharePayload(
  recap: YearEndRecap,
  theme: YearEndStyle,
  includeMoment: boolean,
): YearEndShareCardPayload {
  const moment = includeMoment && recapMoment(recap);
  return {
    cardType: "recap",
    recapKind: "year-end",
    recapKey: YEAR_END_RECAP_KEY,
    theme,
    format: "story",
    totalLogs: recap.totalLogs,
    typeCounts: {
      movie: recap.typeCounts.movie,
      series: recap.typeCounts.series,
      book: recap.typeCounts.book,
    },
    posterItems: recap.posters
      .slice(0, 6)
      .map(({ title, titleType, posterUrl }) => ({
        title: title.trim().slice(0, 240),
        titleType: titleType as TitleType,
        posterUrl: yearEndCoverUrl(posterUrl),
      })),
    ...(moment ? { moment } : {}),
  };
}

/** Canonical catalog cover URLs can be included in a portable, unauthenticated card request. */
export function yearEndCoverUrl(
  source: string | null | undefined,
): string | null {
  if (!source || source.length > 2048) return null;
  try {
    const url = new URL(originalBookCoverUrl(source) ?? source);
    if (
      !["https:", "http:"].includes(url.protocol) ||
      url.username ||
      url.password ||
      url.port
    ) {
      return null;
    }
    url.protocol = "https:";
    url.hash = "";
    const { hostname, pathname, searchParams } = url;
    if (
      hostname === "image.tmdb.org" &&
      /^\/t\/p\/(?:w\d+|original)\/[\w.-]+$/.test(pathname)
    ) {
      return `https://image.tmdb.org${pathname.replace(/\/p\/[^/]+\//, "/p/w780/")}`;
    }
    if (
      hostname === "t1.daumcdn.net" &&
      /^\/lbook\/image\/\d+$/.test(pathname)
    ) {
      const timestamp = searchParams.get("timestamp");
      return (
        url.origin +
        pathname +
        (timestamp && /^\d+$/.test(timestamp) ? `?timestamp=${timestamp}` : "")
      );
    }
    if (hostname === "books.google.com" && pathname === "/books/content") {
      const id = searchParams.get("id");
      if (!id || !/^[\w-]+$/.test(id)) return null;
      return `https://books.google.com/books/content?id=${id}&printsec=frontcover&img=1&zoom=1`;
    }
    if (
      (hostname === "bookthumb-phinf.pstatic.net" ||
        hostname === "shopping-phinf.pstatic.net") &&
      /^\/(?:cover\/|main_)[\w./-]+$/.test(pathname)
    ) {
      return url.origin + pathname;
    }
    return null;
  } catch {
    return null;
  }
}
