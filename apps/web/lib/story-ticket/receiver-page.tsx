import type { Metadata } from "next";
import { cache } from "react";
import TicketReceiver from "@/components/story-ticket/TicketReceiver";
import { absoluteUrl } from "@/lib/seo";
import { fetchTicketPreview } from "@/lib/story-ticket/backend";
import { storyTicketCopy } from "@/lib/story-ticket/copy";
import { publicPlatformLabel } from "@/lib/story-ticket/links";
import {
  type TicketLocale,
  type TicketPreview,
  ticketPath,
} from "@/lib/story-ticket/model";

export type TicketPageProps = { params: Promise<{ code: string }> };
const readPreview = cache(fetchTicketPreview);

function previewTitle(ticket: TicketPreview, locale: TicketLocale) {
  const book = ticket.title.type === "book";
  const done = ticket.status === "DONE";
  if (locale === "ko") {
    if (book) return done ? "직접 읽고 건네는 티켓" : "지금 읽으며 건네는 티켓";
    return done ? "직접 보고 건네는 티켓" : "지금 보며 건네는 티켓";
  }
  if (book) return done ? "Read & passed to you" : "Reading & passed to you";
  return done ? "Watched & passed to you" : "Watching & passed to you";
}

export async function storyTicketMetadata(
  { params }: TicketPageProps,
  locale: TicketLocale,
): Promise<Metadata> {
  const { code } = await params;
  const preview = await readPreview(code);
  const copy = storyTicketCopy[locale];
  if (preview.kind !== "open") {
    const description =
      preview.kind === "closed" ? copy.closed : copy.loadError;
    return {
      title: `${copy.title} · ${copy.home}`,
      description,
      openGraph: { title: copy.title, description },
    };
  }

  const { ticket } = preview;
  const title = `${ticket.title.name} — ${previewTitle(ticket, locale)}`;
  const book = ticket.title.type === "book";
  const platform = publicPlatformLabel(ticket, locale);
  const summary =
    locale === "ko"
      ? `친구가 건넨 이야기 티켓을 열어 어디서 ${book ? "읽을" : "볼"} 수 있는지 확인하거나 내 타임라인에 담아 두세요. · ottline (오티티라인)`
      : `Open this story ticket to see where to ${book ? "read" : "watch"} or save it for later in ottline.`;
  const description = platform ? `${platform} · ${summary}` : summary;
  const image = {
    url: absoluteUrl(`${ticketPath(locale, code)}/preview`),
    width: 1200,
    height: 630,
    alt: ticket.title.name,
  };
  return {
    title,
    description,
    openGraph: {
      type: "website",
      title,
      description,
      images: [image],
      siteName: copy.home,
    },
    twitter: {
      card: "summary_large_image",
      title,
      description,
      images: [image],
    },
  };
}

export async function storyTicketPage(
  { params }: TicketPageProps,
  locale: TicketLocale,
) {
  const { code } = await params;
  const preview = await readPreview(code);
  return (
    <TicketReceiver
      code={code}
      locale={locale}
      initiallyClosed={preview.kind === "closed"}
    />
  );
}
