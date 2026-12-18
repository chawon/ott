import { normalizeBookIsbn13 } from "@/lib/bookshelf";
import { googleBooksUrl } from "@/lib/googleBooks";
import type { DiscussionListItem, TitleSearchItem } from "@/lib/types";

// Only the popular rail opts into this hint. Keep the base title unchanged
// for deduplication, catalog writes and past records.
export function latestPopularSeason(item: TitleSearchItem) {
  const season = item.latestSeason;
  return item.type === "series" &&
    item.provider === "TMDB" &&
    season &&
    Number.isInteger(season.seasonNumber) &&
    season.seasonNumber >= 2 &&
    Number.isInteger(season.year)
    ? season
    : null;
}

function titleFallbackKey({
  type,
  name,
  year,
}: {
  type: string;
  name: string;
  year?: number | null;
}) {
  return `${type}:${name.trim().toLowerCase()}:${year ?? ""}`;
}

export function selectPopularTitleFillers(
  discussions: DiscussionListItem[],
  trends: TitleSearchItem[],
  limit: number,
) {
  const providerKeys = new Set(
    discussions
      .map((item) =>
        item.titleProvider && item.titleProviderId
          ? `${item.titleProvider}:${item.titleProviderId}`
          : null,
      )
      .filter((key): key is string => Boolean(key)),
  );
  const fallbackKeys = new Set(
    discussions.map((item) =>
      titleFallbackKey({
        type: item.titleType,
        name: item.titleName,
        year: item.titleYear,
      }),
    ),
  );
  const selected: TitleSearchItem[] = [];

  for (const item of trends) {
    if (selected.length >= limit) break;
    const providerKey = `${item.provider}:${item.providerId}`;
    const fallbackKey = titleFallbackKey(item);
    if (providerKeys.has(providerKey) || fallbackKeys.has(fallbackKey)) {
      continue;
    }
    providerKeys.add(providerKey);
    fallbackKeys.add(fallbackKey);
    selected.push(item);
  }

  return selected;
}

// A work can have several editions with the same name and year. Never use
// the video fallback key to remove books from either row.
function sameEdition(a: TitleSearchItem, b: TitleSearchItem) {
  if (a.titleId && a.titleId === b.titleId) return true;
  if (
    a.provider === b.provider &&
    a.providerId &&
    a.providerId === b.providerId
  )
    return true;
  const isbn = normalizeBookIsbn13(a);
  return isbn !== null && isbn === normalizeBookIsbn13(b);
}

export function selectBookRails(
  discussions: TitleSearchItem[],
  trends: TitleSearchItem[],
) {
  const recent: TitleSearchItem[] = [];
  const popular: TitleSearchItem[] = [];
  for (const item of discussions) {
    if (!recent.some((other) => sameEdition(other, item)))
      recent.push({ ...item });
  }
  for (const item of trends) {
    const discussed = recent.find((other) => sameEdition(other, item));
    if (discussed) {
      // Keep Google's attribution when the edition already appears in Together.
      discussed.sourceUrl ??= googleBooksUrl(item);
    } else if (!popular.some((other) => sameEdition(other, item))) {
      popular.push(item);
    }
  }
  return { recent, popular };
}
