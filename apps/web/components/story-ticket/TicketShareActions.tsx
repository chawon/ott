"use client";

import * as Dialog from "@radix-ui/react-dialog";
import { ArrowUpRight, Copy, Share2 } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { trackStoryTicketEvent } from "@/lib/analytics";
import {
  closeStoryTicket,
  TicketRequestError,
} from "@/lib/story-ticket/client";
import { storyTicketCopy } from "@/lib/story-ticket/copy";
import { type TicketLocale, ticketPath } from "@/lib/story-ticket/model";
import type { TitleType } from "@/lib/types";
import styles from "./ticket.module.css";

export default function TicketShareActions({
  code,
  title,
  titleType,
  locale,
  onClosed,
}: {
  code: string;
  title: string;
  titleType: TitleType;
  locale: TicketLocale;
  onClosed: () => void;
}) {
  const copy = storyTicketCopy[locale];
  const [notice, setNotice] = useState("");
  const [manual, setManual] = useState<string | null>(null);
  const [canShare, setCanShare] = useState(false);
  const [closing, setClosing] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const manualInput = useRef<HTMLInputElement>(null);
  const closeInFlight = useRef(false);

  useEffect(() => {
    setCanShare(typeof navigator.share === "function");
  }, []);
  useEffect(() => {
    if (!manual) return;
    manualInput.current?.focus();
    manualInput.current?.select();
  }, [manual]);

  function url() {
    return new URL(ticketPath(locale, code), window.location.origin).href;
  }
  async function copyLink() {
    try {
      await navigator.clipboard.writeText(url());
      setManual(null);
      setNotice(copy.copied);
      void trackStoryTicketEvent(locale, {
        name: "story_ticket_copy",
        titleType,
        viewerRole: "sender_self",
      });
    } catch {
      setManual(url());
      setNotice(copy.manual);
    }
  }
  async function shareLink() {
    try {
      await navigator.share({ title, url: url() });
      setNotice(copy.shared);
      void trackStoryTicketEvent(locale, {
        name: "story_ticket_share",
        titleType,
        viewerRole: "sender_self",
      });
    } catch (error) {
      if (error instanceof Error && error.name === "AbortError") return;
      setManual(url());
      setNotice(copy.manual);
    }
  }
  async function close() {
    if (closeInFlight.current) return;
    closeInFlight.current = true;
    setClosing(true);
    setNotice("");
    try {
      await closeStoryTicket(code);
      setConfirm(false);
      onClosed();
    } catch (error) {
      setNotice(
        copy[
          error instanceof TicketRequestError ? error.problem : "requestError"
        ],
      );
    } finally {
      closeInFlight.current = false;
      setClosing(false);
    }
  }

  return (
    <div data-clarity-mask="True">
      <div className={styles.ownerActions}>
        {canShare ? (
          <button
            type="button"
            className={styles.button}
            onClick={() => void shareLink()}
          >
            <Share2 aria-hidden="true" size={17} />
            {copy.share}
          </button>
        ) : null}
        <button
          type="button"
          className={styles.button}
          onClick={() => void copyLink()}
        >
          <Copy aria-hidden="true" size={17} />
          {copy.copy}
        </button>
        <button
          type="button"
          className={styles.button}
          onClick={() => window.open(url(), "_blank", "noopener,noreferrer")}
        >
          {copy.open}
          <ArrowUpRight aria-hidden="true" size={17} />
        </button>
        <Dialog.Root
          open={confirm}
          onOpenChange={(open) => {
            if (!closeInFlight.current) setConfirm(open);
          }}
        >
          <Dialog.Trigger asChild>
            <button type="button" className={styles.textButton}>
              {copy.close}
            </button>
          </Dialog.Trigger>
          <Dialog.Portal>
            <Dialog.Overlay className="fixed inset-0 z-[70] bg-black/45" />
            <Dialog.Content
              className="fixed left-1/2 top-1/2 z-[71] grid w-[calc(100%-2rem)] max-w-sm -translate-x-1/2 -translate-y-1/2 gap-4 rounded-lg border border-border bg-card p-5 text-card-foreground shadow-xl"
              data-clarity-mask="True"
            >
              <Dialog.Title className="text-lg font-semibold">
                {copy.closeQuestion}
              </Dialog.Title>
              <Dialog.Description className={styles.help}>
                {copy.closeDescription}
              </Dialog.Description>
              <div className={styles.ownerActions}>
                <Dialog.Close asChild>
                  <button
                    type="button"
                    className={styles.button}
                    disabled={closing}
                  >
                    {copy.closeCancel}
                  </button>
                </Dialog.Close>
                <button
                  type="button"
                  className={styles.primary}
                  disabled={closing}
                  onClick={() => void close()}
                >
                  {copy.close}
                </button>
              </div>
              {notice ? (
                <p role="status" className={styles.help}>
                  {notice}
                </p>
              ) : null}
            </Dialog.Content>
          </Dialog.Portal>
        </Dialog.Root>
      </div>
      {manual ? (
        <input
          ref={manualInput}
          className={styles.linkInput}
          aria-label={copy.link}
          readOnly
          value={manual}
          onFocus={(event) => event.currentTarget.select()}
        />
      ) : null}
      {!confirm && notice ? (
        <p role="status" className={styles.help}>
          {notice}
        </p>
      ) : null}
    </div>
  );
}
