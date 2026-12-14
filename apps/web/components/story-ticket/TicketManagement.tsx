"use client";

import { useEffect, useState } from "react";
import {
  listStoryTickets,
  type TicketProblem,
  TicketRequestError,
} from "@/lib/story-ticket/client";
import { storyTicketCopy } from "@/lib/story-ticket/copy";
import type { OwnedTicket, TicketLocale } from "@/lib/story-ticket/model";
import { markTicketOwner } from "@/lib/story-ticket/viewer";
import TicketShareActions from "./TicketShareActions";
import styles from "./ticket.module.css";

export default function TicketManagement({
  locale,
  logId,
  recentCode,
}: {
  locale: TicketLocale;
  logId?: string;
  recentCode?: string;
}) {
  const copy = storyTicketCopy[locale];
  const [items, setItems] = useState<OwnedTicket[]>([]);
  const [cursor, setCursor] = useState<string | null>();
  const [request, setRequest] = useState<{ cursor?: string }>({});
  const [problem, setProblem] = useState<TicketProblem | null>(null);
  const [loading, setLoading] = useState(true);
  const [closed, setClosed] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setProblem(null);
    void listStoryTickets(logId, request.cursor, controller.signal)
      .then(async (page) => {
        if (controller.signal.aborted) return;
        // Write sequentially because each marker updates the same browser list.
        for (const item of page.items) {
          if (controller.signal.aborted) return;
          await markTicketOwner(item.code);
        }
        if (controller.signal.aborted) return;
        setItems((current) =>
          request.cursor ? [...current, ...page.items] : page.items,
        );
        setCursor(page.nextCursor ?? null);
        setLoading(false);
      })
      .catch((error) => {
        if (controller.signal.aborted) return;
        setProblem(
          error instanceof TicketRequestError ? error.problem : "requestError",
        );
        setLoading(false);
      });
    return () => controller.abort();
  }, [logId, request]);

  useEffect(() => {
    function reset() {
      setItems([]);
      setClosed(false);
      setRequest({});
    }
    window.addEventListener("auth:revoked", reset);
    window.addEventListener("auth:changed", reset);
    return () => {
      window.removeEventListener("auth:revoked", reset);
      window.removeEventListener("auth:changed", reset);
    };
  }, []);

  const visible = items.filter(({ code }) => code !== recentCode);
  return (
    <div className={styles.stack} data-clarity-mask="True">
      {closed ? <p role="status">{copy.closeDone}</p> : null}
      {visible.length > 0 ? (
        <ul className={styles.list}>
          {visible.map(({ code, title, issuedAt }) => (
            <li key={code} className={styles.stack}>
              <div>
                <p className="font-semibold">{title.name}</p>
                <p className={styles.help}>
                  {new Intl.DateTimeFormat(locale, {
                    dateStyle: "medium",
                    timeStyle: "short",
                  }).format(new Date(issuedAt))}
                </p>
              </div>
              <TicketShareActions
                code={code}
                title={title.name}
                titleType={title.type}
                locale={locale}
                onClosed={() => {
                  setItems((current) =>
                    current.filter((item) => item.code !== code),
                  );
                  setClosed(true);
                }}
              />
            </li>
          ))}
        </ul>
      ) : null}
      {loading ? (
        <p className={styles.help} role="status">
          {copy.waiting}
        </p>
      ) : null}
      {!loading && !problem && visible.length === 0 && !recentCode ? (
        <p className={styles.help}>{copy.none}</p>
      ) : null}
      {!loading && problem ? (
        <div>
          <p className={styles.help} role="status">
            {copy[problem]}
          </p>
          <button
            type="button"
            className={styles.button}
            onClick={() => setRequest({ cursor: request.cursor })}
          >
            {copy.retry}
          </button>
        </div>
      ) : null}
      {!loading && !problem && cursor ? (
        <button
          type="button"
          className={styles.button}
          onClick={() => setRequest({ cursor })}
        >
          {copy.more}
        </button>
      ) : null}
    </div>
  );
}
