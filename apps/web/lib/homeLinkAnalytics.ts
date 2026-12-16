import { trackEvent } from "./analytics";
import { readRecordState } from "./recordState";
import type { TitleType } from "./types";

type TogetherEntry = "tab" | "home_preview" | "home_view_all";

let previous: { route: string; at: number } | undefined;

function isNewNavigation(href: string) {
  const route = `${window.location.pathname}→${href}`;
  const at = performance.now();
  if (previous?.route === route && at - previous.at < 500) return false;
  previous = { route, at };
  return true;
}

export async function trackTogetherOpen(
  source: TogetherEntry,
  href = "/public",
) {
  if (!isNewNavigation(href)) return;
  const recordState = await readRecordState();
  if (
    recordState === "loading" ||
    (source !== "tab" && recordState !== "empty")
  )
    return;
  await trackEvent("together_open", { source, recordState });
}

export function trackHomeWishlistClick(titleType: TitleType, href: string) {
  if (isNewNavigation(href))
    void trackEvent("home_wishlist_click", { titleType });
}
