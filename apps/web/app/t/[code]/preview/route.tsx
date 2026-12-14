import { storyTicketImage } from "@/lib/story-ticket/preview-image";
import type { TicketPageProps } from "@/lib/story-ticket/receiver-page";

export const runtime = "nodejs";

export function GET(_request: Request, props: TicketPageProps) {
  return storyTicketImage(props, "ko");
}
