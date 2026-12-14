"use client";

import { useEffect, useRef, useState } from "react";
import { trackStoryTicketEvent } from "@/lib/analytics";
import { isProfileComplete } from "@/lib/profile";
import {
  issueStoryTicket,
  readSourceRecord,
  type TicketProblem,
  TicketRequestError,
} from "@/lib/story-ticket/client";
import { storyTicketCopy } from "@/lib/story-ticket/copy";
import {
  defaultTicketOptions,
  type IssuedTicket,
  previewTicket,
  type TicketLocale,
  type TicketOptions,
} from "@/lib/story-ticket/model";
import { markTicketOwner } from "@/lib/story-ticket/viewer";
import type { UserProfile, WatchLog } from "@/lib/types";
import { ratingDisplay } from "@/lib/utils";
import TicketCard from "./TicketCard";
import TicketManagement from "./TicketManagement";
import TicketShareActions from "./TicketShareActions";
import styles from "./ticket.module.css";

export default function TicketPublisher({
  log,
  profile,
  locale,
}: {
  log: WatchLog;
  profile: UserProfile | null;
  locale: TicketLocale;
}) {
  const copy = storyTicketCopy[locale];
  const [source, setSource] = useState<Awaited<
    ReturnType<typeof readSourceRecord>
  > | null>(null);
  const [options, setOptions] = useState(defaultTicketOptions);
  const [problem, setProblem] = useState<TicketProblem | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [pending, setPending] = useState(false);
  const [issuing, setIssuing] = useState(false);
  const [issued, setIssued] = useState<IssuedTicket | null>(null);
  const [notice, setNotice] = useState("");
  const [manage, setManage] = useState(false);
  const inFlight = useRef(false);
  const pendingOptions = useRef<TicketOptions | null>(null);
  const generation = useRef(0);

  // biome-ignore lint/correctness/useExhaustiveDependencies: The retry button starts a fresh read of the record version.
  useEffect(() => {
    const controller = new AbortController();
    setSource(null);
    setProblem(null);
    void readSourceRecord(log, controller.signal)
      .then((value) => {
        if (controller.signal.aborted) return;
        setSource(value);
        setOptions({
          ...defaultTicketOptions,
          includeRating: Boolean(
            ratingDisplay(value.log.rating, value.log.title.type),
          ),
        });
      })
      .catch((error) => {
        if (controller.signal.aborted) return;
        setProblem(
          error instanceof TicketRequestError ? error.problem : "requestError",
        );
      });
    return () => controller.abort();
  }, [log, attempt]);

  useEffect(() => {
    function reset() {
      ++generation.current;
      pendingOptions.current = null;
      setIssued(null);
      setPending(false);
      setManage(false);
      setNotice("");
      setAttempt((value) => value + 1);
    }
    window.addEventListener("auth:revoked", reset);
    window.addEventListener("auth:changed", reset);
    return () => {
      ++generation.current;
      window.removeEventListener("auth:revoked", reset);
      window.removeEventListener("auth:changed", reset);
    };
  }, []);

  async function issue() {
    if (!source || inFlight.current) return;
    const currentGeneration = generation.current;
    inFlight.current = true;
    setIssuing(true);
    setProblem(null);
    setNotice("");
    const submittedOptions = pendingOptions.current ?? {
      ...options,
      includeProfile: options.includeProfile && validProfile,
    };
    try {
      const result = await issueStoryTicket(source, submittedOptions);
      await markTicketOwner(result.code);
      void trackStoryTicketEvent(locale, {
        name: "story_ticket_issue",
        titleType: result.ticket.title.type,
        viewerRole: "sender_self",
      });
      if (generation.current !== currentGeneration) return;
      pendingOptions.current = null;
      setIssued(result);
      setPending(false);
      setNotice(copy.issued);
    } catch (error) {
      if (generation.current !== currentGeneration) return;
      const retrySame =
        error instanceof TicketRequestError && error.retrySameIssue;
      pendingOptions.current = retrySame ? submittedOptions : null;
      setProblem(
        error instanceof TicketRequestError ? error.problem : "requestError",
      );
      setPending(retrySame);
    } finally {
      inFlight.current = false;
      setIssuing(false);
    }
  }

  const validProfile = Boolean(
    source &&
      profile?.userId === source.identity.userId &&
      isProfileComplete(profile),
  );
  const snapshot =
    source &&
    previewTicket(
      source.log,
      {
        ...options,
        includeProfile: options.includeProfile && validProfile,
      },
      profile,
    );
  const choices = [
    [
      copy.rating,
      "includeRating",
      Boolean(
        source && ratingDisplay(source.log.rating, source.log.title.type),
      ),
    ],
    [copy.note, "includeNote", Boolean(source?.log.note?.trim())],
    [copy.profile, "includeProfile", validProfile],
    [
      copy.context,
      "includePlace",
      Boolean(source?.log.place || source?.log.occasion),
    ],
  ] as const;

  return (
    <div className={styles.stack} data-clarity-mask="True">
      <p className={styles.help}>
        {copy.intro} {copy.disclosure}
      </p>
      {issued ? (
        <>
          <TicketCard ticket={issued.ticket} locale={locale} />
          <TicketShareActions
            code={issued.code}
            title={issued.ticket.title.name}
            titleType={issued.ticket.title.type}
            locale={locale}
            onClosed={() => {
              setIssued(null);
              setNotice(copy.closeDone);
            }}
          />
          <button
            type="button"
            className={styles.button}
            onClick={() => {
              setIssued(null);
              setNotice("");
              setAttempt((value) => value + 1);
            }}
          >
            {copy.another}
          </button>
        </>
      ) : snapshot ? (
        <>
          <h3 className="font-semibold">{copy.preview}</h3>
          <TicketCard ticket={snapshot} locale={locale} />
          <fieldset disabled={issuing || pending}>
            <legend className={styles.help}>{copy.choices}</legend>
            {choices.map(([label, field, available]) => (
              <label key={field} className={styles.choice}>
                <input
                  type="checkbox"
                  checked={available && options[field]}
                  disabled={!available}
                  onChange={(event) => {
                    const checked = event.currentTarget.checked;
                    setOptions((current) =>
                      field === "includePlace"
                        ? {
                            ...current,
                            includePlace: checked,
                            includeOccasion: checked,
                          }
                        : { ...current, [field]: checked },
                    );
                  }}
                />
                <span>{label}</span>
              </label>
            ))}
          </fieldset>
          {pending ? <p className={styles.help}>{copy.pending}</p> : null}
          {problem === "changed" || problem === "sync" ? (
            <button
              type="button"
              className={styles.button}
              onClick={() => setAttempt((value) => value + 1)}
            >
              {copy.retry}
            </button>
          ) : (
            <button
              type="button"
              className={styles.primary}
              disabled={issuing}
              onClick={() => void issue()}
            >
              {issuing ? copy.issuing : pending ? copy.retry : copy.issue}
            </button>
          )}
        </>
      ) : problem ? (
        <button
          type="button"
          className={styles.button}
          onClick={() => setAttempt((value) => value + 1)}
        >
          {copy.retry}
        </button>
      ) : (
        <p className={styles.help} role="status">
          {copy.waiting}
        </p>
      )}
      {problem || notice ? (
        <p className={styles.help} role="status">
          {problem ? copy[problem] : notice}
        </p>
      ) : null}
      <div>
        <button
          type="button"
          className={styles.textButton}
          aria-expanded={manage}
          onClick={() => setManage((value) => !value)}
        >
          {copy.manage}
        </button>
        {manage ? (
          <TicketManagement
            key={issued?.code ?? log.id}
            locale={locale}
            logId={log.id}
            recentCode={issued?.code}
          />
        ) : null}
      </div>
    </div>
  );
}
