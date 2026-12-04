import { originalBookCoverUrl } from "./bookCover";

export const publicCatalogCoverOrigins = [
  "https://image.tmdb.org",
  "https://t1.daumcdn.net",
  "https://books.google.com",
  "https://bookthumb-phinf.pstatic.net",
  "https://shopping-phinf.pstatic.net",
] as const;

/** Canonical catalog cover URLs are safe to include in an external card or widget. */
export function publicCatalogCoverUrl(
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
