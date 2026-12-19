import type { ReactNode } from "react";
import TicketLayout from "@/lib/story-ticket/layout";
import "../../globals.css";

export { metadata, viewport } from "@/lib/story-ticket/layout";

export default function Layout({ children }: { children: ReactNode }) {
  return <TicketLayout locale="en">{children}</TicketLayout>;
}
