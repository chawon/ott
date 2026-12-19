import { z } from "zod";

import {
  type AiTimelineLog,
  readTimeline,
  timelineInput,
} from "@/lib/ai/timeline";

export const chatGptTimelineInput = timelineInput.extend({
  sort: z.enum(["history"]).optional(),
  ott: z.string().optional(),
});

function projectLog(log: AiTimelineLog): AiTimelineLog {
  const { title, status, rating, ott, watchedAt, note, place, occasion } = log;
  return {
    title,
    status,
    rating,
    ott,
    watchedAt,
    ...(note?.trim() ? { note } : {}),
    ...(place ? { place } : {}),
    ...(occasion ? { occasion } : {}),
  };
}

export async function listLogs(
  token: string,
  input: z.infer<typeof chatGptTimelineInput>,
  includeContext: boolean,
) {
  const result = await readTimeline(
    "/api/chatgpt/timeline/v2/logs",
    token,
    { ...input, ott: input.ott?.trim() },
    includeContext,
  );
  if (!("items" in result)) return result;
  if (!includeContext && (input.place || input.occasion)) {
    return { state: "context_consent_required" } as const;
  }
  return { state: result.state, items: result.items.map(projectLog) };
}
