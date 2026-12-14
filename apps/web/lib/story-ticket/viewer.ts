import { type TicketViewerRole, trackStoryTicketEvent } from "../analytics";
import type { TitleType } from "../types";
import { publicTicketHash, type TicketLocale } from "./model";

const issuedKey = "ottline.story-ticket-owner-hashes";

function ownerHashes(): string[] {
  const value: unknown = JSON.parse(localStorage.getItem(issuedKey) ?? "[]");
  return Array.isArray(value)
    ? value.filter((item): item is string => typeof item === "string")
    : [];
}

export async function markTicketOwner(code: string) {
  try {
    const hash = await publicTicketHash(code);
    if (!hash) return;
    const hashes = ownerHashes().filter((value) => value !== hash);
    localStorage.setItem(
      issuedKey,
      JSON.stringify([hash, ...hashes].slice(0, 100)),
    );
  } catch {
    // The link remains usable when local storage is unavailable.
  }
}

export async function storyTicketViewer(
  code: string,
): Promise<TicketViewerRole> {
  try {
    const hash = await publicTicketHash(code);
    return hash && ownerHashes().includes(hash) ? "sender_self" : "recipient";
  } catch {
    return "recipient";
  }
}

const sentThisView = new Set<TicketViewerRole>();
export async function trackTicketOpen(
  locale: TicketLocale,
  titleType: TitleType,
  viewerRole: TicketViewerRole,
) {
  if (
    document.visibilityState !== "visible" ||
    /bot|crawler|spider|preview|facebookexternalhit|kakaotalk-scrap|WhatsApp\//i.test(
      navigator.userAgent,
    )
  )
    return;
  const marker = `ottline.story-ticket-open:${viewerRole}`;
  if (sentThisView.has(viewerRole)) return;
  try {
    if (sessionStorage.getItem(marker)) return;
  } catch {}
  sentThisView.add(viewerRole);
  if (
    !(await trackStoryTicketEvent(locale, {
      name: "story_ticket_open",
      titleType,
      viewerRole,
    }))
  ) {
    sentThisView.delete(viewerRole);
    return;
  }
  try {
    sessionStorage.setItem(marker, "1");
  } catch {}
}
