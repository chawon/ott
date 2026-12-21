"use client";

import { type CalendarEventName, ensureSessionId, trackEvent } from "./analytics";
import {
  ensureAnalyticsClientId,
  getLocalRecordScopeKey,
  getUserId,
  isLocalRecordCacheProtected,
} from "./localStore";
import type { RecallEligibility } from "./timelineCalendarApi";
import { safeUUID } from "./utils";

export type RecallEventEvaluation = { evaluationId: string; policyVersion: "v1" };
type RecallEventProperties = RecallEventEvaluation & {
  eligibility: RecallEligibility;
  source: "server" | "unknown";
  complete: boolean;
};
type CalendarEvent =
  | { name: "calendar_entry_impression" | "calendar_open" | "calendar_month_change" | "calendar_day_select" }
  | { name: "recall_eligibility"; properties: RecallEventProperties }
  | { name: "recall_impression" | "recall_detail_open"; properties: RecallEventEvaluation };

const QUEUE = "watchlog.timelineCalendar.event.";
const SEEN = "watchlog.timelineCalendar.seen.";
const RECALL_RETURN = "watchlog.timelineCalendar.recallDetail";
const MAX_AGE = 35 * 24 * 60 * 60 * 1000;
type PendingEvent = {
  name: CalendarEventName;
  properties: Record<string, unknown>;
  eventId: string;
  occurredAt: string;
  sessionId: string;
  owner: string | null;
  clientId: string;
};

let flushing = false;
let flushAgain = false;

export async function flushCalendarEvents() {
  if (typeof window === "undefined" || !navigator.onLine || isLocalRecordCacheProtected()) return;
  if (flushing) {
    flushAgain = true;
    return;
  }
  flushing = true;
  try {
    do {
      flushAgain = false;
      const owner = getUserId();
      const keys = Object.keys(localStorage).filter((key) => key.startsWith(QUEUE));
      if (!keys.length) return;
      const clientId = ensureAnalyticsClientId();
      for (const key of keys) {
        if (getUserId() !== owner || isLocalRecordCacheProtected() || !navigator.onLine) return;
        const raw = localStorage.getItem(key);
        if (!raw) continue;
        let event: PendingEvent;
        try {
          event = JSON.parse(raw) as PendingEvent;
        } catch {
          localStorage.removeItem(key);
          continue;
        }
        const time = Date.parse(event?.occurredAt);
        if (!Number.isFinite(time) || Date.now() - time > MAX_AGE) {
          localStorage.removeItem(key);
          continue;
        }
        if (event.owner !== owner || event.clientId !== clientId) continue;
        const sent = await trackEvent(event.name, event.properties, event);
        if (!sent) break;
        localStorage.removeItem(key);
      }
    } while (flushAgain);
  } catch {
    // Analytics is optional when storage or the network is unavailable.
  } finally {
    flushing = false;
  }
}

export function queueCalendarEvent(event: CalendarEvent, once?: string) {
  try {
    if (isLocalRecordCacheProtected()) return;
    const owner = getUserId();
    const clientId = ensureAnalyticsClientId();
    const sessionId = ensureSessionId();
    const seen = once && `${SEEN}${owner ?? clientId}.${event.name}.${once}`;
    if (seen && sessionStorage.getItem(seen)) return;
    const eventId = safeUUID();
    const properties: Record<string, unknown> = {};
    if ("properties" in event) {
      properties.evaluationId = event.properties.evaluationId;
      properties.policyVersion = event.properties.policyVersion;
      if (event.name === "recall_eligibility") {
        properties.eligibility = event.properties.eligibility;
        properties.source = event.properties.source;
        properties.complete = event.properties.complete;
      }
    }
    const item: PendingEvent = {
      name: event.name,
      properties,
      eventId,
      occurredAt: new Date().toISOString(),
      sessionId,
      owner,
      clientId,
    };
    localStorage.setItem(`${QUEUE}${eventId}`, JSON.stringify(item));
    if (seen) sessionStorage.setItem(seen, eventId);
    void flushCalendarEvents();
  } catch {
    // A record view is still usable when analytics storage is unavailable.
  }
}

export function rememberRecallDetail(logId: string, evaluation: RecallEventEvaluation) {
  try {
    sessionStorage.setItem(RECALL_RETURN, JSON.stringify({
      logId,
      scope: getLocalRecordScopeKey(),
      evaluation: { evaluationId: evaluation.evaluationId, policyVersion: evaluation.policyVersion },
    }));
  } catch {
    // Opening the detail does not require analytics.
  }
}

export function trackRecallDetail(logId: string) {
  try {
    const raw = sessionStorage.getItem(RECALL_RETURN);
    if (!raw) return;
    const pending = JSON.parse(raw);
    if (pending.scope !== getLocalRecordScopeKey() || pending.logId !== logId) return;
    sessionStorage.removeItem(RECALL_RETURN);
    const evaluation: RecallEventEvaluation = pending.evaluation;
    if (evaluation.policyVersion !== "v1" || typeof evaluation.evaluationId !== "string") return;
    queueCalendarEvent(
      { name: "recall_detail_open", properties: evaluation },
      evaluation.evaluationId,
    );
  } catch {
    // Analytics failures do not interrupt the detail.
  }
}
