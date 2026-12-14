"use client";

import { BookOpen, Clapperboard, Ticket } from "lucide-react";
import Image from "next/image";
import { useTranslations } from "next-intl";
import { avatarSrc } from "@/lib/profile";
import { storyTicketCopy } from "@/lib/story-ticket/copy";
import {
  formatTicketDate,
  type StoryTicket,
  type TicketLocale,
} from "@/lib/story-ticket/model";
import { ratingDisplay, statusLabel } from "@/lib/utils";
import styles from "./ticket.module.css";

export default function TicketCard({
  ticket,
  locale,
  received = false,
}: {
  ticket: StoryTicket;
  locale: TicketLocale;
  received?: boolean;
}) {
  const copy = storyTicketCopy[locale];
  const common = useTranslations("Common");
  const feelings = useTranslations("QuickLogCard");
  const states = useTranslations("Status");
  const { title } = ticket;
  const book = title.type === "book";
  const rating = ratingDisplay(ticket.rating, title.type, feelings);
  const signed = Boolean(ticket.nickname && ticket.personaKey);
  const Title = received ? "h1" : "h3";
  const CoverIcon = book ? BookOpen : Clapperboard;
  const moment = [
    ticket.place && common(`placeLabels.${ticket.place}`),
    ticket.occasion && common(`occasionLabels.${ticket.occasion}`),
  ]
    .filter(Boolean)
    .join(" · ");
  const details = [
    formatTicketDate(ticket.watchedOn, locale),
    ticket.ott,
    ticket.seasonNumber != null && copy.season(ticket.seasonNumber),
    ticket.episodeNumber != null && copy.episode(ticket.episodeNumber),
  ]
    .filter(Boolean)
    .join(" · ");

  return (
    <article className={styles.card} aria-label={copy.title}>
      <div className={styles.cardWork}>
        <div className={styles.cover}>
          {title.posterUrl ? (
            <Image
              src={title.posterUrl}
              alt=""
              fill
              unoptimized
              referrerPolicy="no-referrer"
              onLoad={(event) => {
                event.currentTarget.dataset.loaded = "true";
              }}
            />
          ) : null}
          <CoverIcon aria-hidden="true" size={27} />
        </div>
        <div className={styles.workDetails}>
          <p className={styles.media}>
            {[copy[title.type], title.year].filter(Boolean).join(" · ")}
          </p>
          <Title>{title.name}</Title>
          {book && (title.author || title.publisher) ? (
            <p className={styles.media}>
              {[title.author, title.publisher].filter(Boolean).join(" · ")}
            </p>
          ) : null}
          <span className={styles.stamp}>
            {statusLabel(ticket.status, title.type, states)}
          </span>
        </div>
      </div>
      <div className={styles.stub}>
        <p>{details}</p>
        {rating ? (
          <p className={styles.feeling}>
            <span aria-hidden="true">{rating.emoji}</span> {rating.label}
          </p>
        ) : null}
        {ticket.note ? <p className={styles.note}>{ticket.note}</p> : null}
        {moment ? <p>{moment}</p> : null}
        <p className={styles.signature}>
          {signed ? (
            <Image
              src={avatarSrc(ticket.personaKey)}
              alt=""
              width={30}
              height={30}
              unoptimized
            />
          ) : (
            <Ticket size={17} aria-hidden="true" />
          )}
          {signed ? ticket.nickname : copy.anonymous}
        </p>
      </div>
    </article>
  );
}
