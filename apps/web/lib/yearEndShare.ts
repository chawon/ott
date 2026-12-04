import { publicCatalogCoverUrl as yearEndCoverUrl } from "./publicCatalogCover";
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

export { yearEndCoverUrl };
