import type { FeedbackCategory } from "./types";

export const feedbackCategories: readonly FeedbackCategory[] = ["QUESTION", "BUG", "IDEA", "OTHER"];

export function isFeedbackThreadId(value: string | null | undefined): value is string {
  return typeof value === "string" &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}

export function isFeedbackPage(pathname: string) {
  return /^\/(?:(?:ko|en)\/)?feedback\/?$/.test(pathname);
}

export function isFeedbackWorkerNavigation(request: Request) {
  if (request.method !== "GET") return false;
  const { pathname, searchParams } = new URL(request.url);
  return isFeedbackPage(pathname) &&
    request.headers.get("sec-fetch-dest") === "empty" &&
    request.headers.get("sec-fetch-mode") === "navigate" &&
    request.headers.get("accept")?.includes("text/html") === true &&
    !searchParams.has("_rsc") &&
    !request.headers.has("rsc") &&
    !request.headers.has("next-router-prefetch");
}
