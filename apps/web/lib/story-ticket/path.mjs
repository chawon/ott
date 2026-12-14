export function storyTicketLocale(pathname) {
  const match = /^\/(?:(ko|en)\/)?t(?:\/|$)/.exec(pathname);
  return match ? (match[1] === "en" ? "en" : "ko") : null;
}

export function normalizeStoryTicketPath(pathname) {
  const locale = storyTicketLocale(pathname);
  if (!locale) return pathname;
  return locale === "en" ? "/en/t/[ticket]" : "/t/[ticket]";
}
