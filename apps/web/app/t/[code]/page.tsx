import {
  storyTicketMetadata,
  storyTicketPage,
  type TicketPageProps,
} from "@/lib/story-ticket/receiver-page";

export function generateMetadata(props: TicketPageProps) {
  return storyTicketMetadata(props, "ko");
}

export default function Page(props: TicketPageProps) {
  return storyTicketPage(props, "ko");
}
