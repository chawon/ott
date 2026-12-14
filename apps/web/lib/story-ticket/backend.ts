import { publicTicketPreview, ticketCode } from "./model";

export const ticketPrivateHeaders = {
  "Cache-Control": "no-store",
  "Referrer-Policy": "no-referrer",
  "X-Robots-Tag": "noindex, nofollow",
};

export async function fetchTicketPreview(code: string) {
  if (!ticketCode.safeParse(code).success)
    return { kind: "closed", status: 404 } as const;
  try {
    const response = await fetch(
      new URL(
        `/api/story-tickets/${code}?view=preview`,
        process.env.BACKEND_URL,
      ),
      {
        cache: "no-store",
        redirect: "error",
        signal: AbortSignal.timeout(4500),
      },
    );
    if (response.status === 404 || response.status === 410) {
      return { kind: "closed", status: response.status } as const;
    }
    if (!response.ok) return { kind: "error" } as const;
    const ticket = publicTicketPreview.safeParse(await response.json());
    return ticket.success
      ? ({ kind: "open", ticket: ticket.data } as const)
      : ({ kind: "error" } as const);
  } catch {
    return { kind: "error" } as const;
  }
}
