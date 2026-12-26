import type { FeedbackCategory } from "./types";

export const feedbackCategories: readonly FeedbackCategory[] = ["QUESTION", "BUG", "IDEA", "OTHER"];

export function isFeedbackThreadId(value: string | null | undefined): value is string {
  return typeof value === "string" &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}
