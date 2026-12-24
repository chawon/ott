"use client";

import { useCallback, useEffect, useState } from "react";
import { waitForLocalData } from "./localDataDeadline";
import {
  getDeviceIdentity,
  getLocalRecordScopeKey,
  getTitleLogLocal,
  type DeviceIdentity,
  isLocalRecordCacheProtected,
  listCurrentOutbox,
  readCalendarLogsLocal,
  upsertLogsLocal,
} from "./localStore";
import { getSyncRecordRevision } from "./sync";
import { recordDateInput } from "./recordDate";
import {
  type CalendarLoadState,
  type CalendarNavigation,
  localCalendarDate,
  matchesCalendarFilter,
  shiftCalendarDay,
  shiftCalendarMonth,
} from "./timelineCalendar";
import {
  type CalendarQuery,
  IncompleteCalendarRead,
  readCalendarMonth,
  readRecallEvaluation,
  type RecallEvaluation,
} from "./timelineCalendarApi";
import { queueCalendarEvent } from "./timelineCalendarEvents";
import type { WatchLog } from "./types";
import { safeUUID } from "./utils";

type CalendarEnvironment = { today: string; timeZone: string; online: boolean };

export function useCalendarEnvironment() {
  const [environment, setEnvironment] = useState<CalendarEnvironment | null>(null);

  useEffect(() => {
    function update() {
      const next = {
        today: localCalendarDate(),
        timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone,
        online: navigator.onLine,
      };
      setEnvironment((previous) => previous?.today === next.today &&
        previous.timeZone === next.timeZone && previous.online === next.online
        ? previous : next);
    }
    update();
    const events = ["online", "offline", "focus", "pageshow"];
    for (const event of events) window.addEventListener(event, update);
    document.addEventListener("visibilitychange", update);
    const clock = window.setInterval(update, 60_000);
    return () => {
      for (const event of events) window.removeEventListener(event, update);
      document.removeEventListener("visibilitychange", update);
      window.clearInterval(clock);
    };
  }, []);

  return environment;
}

export function useCalendarRefresh(enabled: boolean) {
  const [attempt, setAttempt] = useState(0);
  const retry = useCallback(() => setAttempt((previous) => previous + 1), []);

  useEffect(() => {
    if (!enabled) return;
    let timeout: number;
    function onSync(event: Event) {
      if ((event as CustomEvent<{ recordsChanged: boolean }>).detail?.recordsChanged === false) return;
      window.clearTimeout(timeout);
      timeout = window.setTimeout(retry, 120);
    }
    window.addEventListener("sync:updated", onSync);
    return () => {
      window.clearTimeout(timeout);
      window.removeEventListener("sync:updated", onSync);
    };
  }, [enabled, retry]);

  return { attempt, retry };
}

type CheckedMonth = { ids: Set<string>; asOf: string };
type CalendarResult = { key: string; state: CalendarLoadState; records: WatchLog[]; asOf: string | null };
const checkedMonths = new Map<string, CheckedMonth>();
const loadingMonth: CalendarResult = { key: "", state: "loading", records: [], asOf: null };

async function readLocalMonth(query: CalendarQuery, checked?: CheckedMonth) {
  const { month, media, wishlist } = query;
  // The indexed strings may retain an offset. Read adjacent ISO dates as well,
  // then place each record on its actual local calendar date.
  const first = shiftCalendarDay(`${month}-01`, -2);
  const end = shiftCalendarDay(`${shiftCalendarMonth(month, 1)}-01`, 2);
  const { records, pending } = await waitForLocalData(readCalendarLogsLocal(first, end));
  return records.filter((log) => {
    if (!matchesCalendarFilter(log, media, wishlist)) return false;
    if (!checked || checked.ids.has(log.id) || pending.has(log.id) || log.syncStatus === "pending" || log.syncStatus === "failed") return true;
    return Date.parse(log.updatedAt) > Date.parse(checked.asOf);
  }).filter((log) => recordDateInput(log.watchedAt).startsWith(`${month}-`));
}

export function useMonthlyCalendar(
  active: boolean,
  scope: string,
  navigation: CalendarNavigation | null,
  environment: CalendarEnvironment | null,
  attempt: number,
) {
  const { month, media, wishlist } = navigation ?? {};
  const timeZone = environment?.timeZone;
  const online = environment?.online;
  const cacheKey = JSON.stringify([scope, month, timeZone, media, wishlist]);
  const [result, setResult] = useState<CalendarResult>(loadingMonth);

  useEffect(() => {
    if (!active || !month || !media || wishlist === undefined || !timeZone || online === undefined) return;
    const controller = new AbortController();
    const current = () => !controller.signal.aborted && getLocalRecordScopeKey() === scope;
    const query = { month, media, wishlist, timeZone };
    const device = getDeviceIdentity();
    const checked = checkedMonths.get(cacheKey);
    let records: WatchLog[] = [];
    const show = (state: CalendarLoadState, asOf = checked?.asOf ?? null) => {
      if (current()) setResult({ key: cacheKey, state, records, asOf });
    };

    async function load() {
      if (isLocalRecordCacheProtected()) {
        show(online ? "error" : "offline");
        return;
      }
      try {
        if (online) setResult((previous) => ({
          key: cacheKey, state: "loading",
          records: previous.key === cacheKey ? previous.records : [],
          asOf: checked?.asOf ?? null,
        }));
        records = await readLocalMonth(query, checked);
        if (!current()) return;
        if (!online || !device) {
          show(online ? "unconnected" : "offline");
          return;
        }
        show("loading");
        const response = await readCalendarMonth(query, device, controller.signal);
        if (!current()) return;
        await waitForLocalData(upsertLogsLocal(response.items, device.userId, device.deviceId));
        if (!current()) return;
        const monthSnapshot = { ids: response.ids, asOf: response.asOf };
        records = await readLocalMonth(query, monthSnapshot);
        if (!current()) return;
        checkedMonths.set(cacheKey, monthSnapshot);
        if (checkedMonths.size > 24) checkedMonths.delete(checkedMonths.keys().next().value!);
        show(navigator.onLine ? "complete" : "offline", response.asOf);
      } catch (error) {
        show(!navigator.onLine ? "offline" : error instanceof IncompleteCalendarRead ? "partial" : "error");
      }
    }

    void load();
    return () => controller.abort();
  }, [active, attempt, cacheKey, media, month, online, scope, timeZone, wishlist]);

  if (result.key !== cacheKey) return loadingMonth;
  if (online === false && result.state !== "offline") return { ...result, state: "offline" as const };
  return result;
}

const DISMISS_PREFIX = "watchlog.timelineCalendar.dismissed.";
let lastRecall: { key: string; revision: number; result: RecallEvaluation } | null = null;
let lastUnknown: { key: string; evaluationId: string } | null = null;

function dismissedRecords(owner: string, weekStart: string): string[] {
  try {
    const value = JSON.parse(localStorage.getItem(DISMISS_PREFIX + owner) ?? "null");
    return value?.weekStart === weekStart && Array.isArray(value.ids) ? value.ids : [];
  } catch {
    return [];
  }
}

export function useTimelineRecall(
  active: boolean,
  scope: string,
  environment: CalendarEnvironment | null,
  attempt: number,
) {
  const timeZone = environment?.timeZone;
  const online = environment?.online;
  const today = environment?.today;
  const key = JSON.stringify([scope, timeZone, today]);
  const [view, setView] = useState<{ key: string; evaluation: RecallEvaluation } | null>(null);
  const [dismissed, setDismissed] = useState<string | null>(null);

  useEffect(() => {
    if (!active || !timeZone || !today || online === undefined || isLocalRecordCacheProtected()) return;
    const device = getDeviceIdentity();
    if (!device) return;
    const { userId } = device;
    const controller = new AbortController();
    const current = () => !controller.signal.aborted && getLocalRecordScopeKey() === scope;
    const revision = getSyncRecordRevision();
    setView(null);

    function markUnknown() {
      if (!current()) return;
      if (lastRecall?.key === key) lastRecall = null;
      if (lastUnknown?.key !== key) lastUnknown = { key, evaluationId: safeUUID() };
      const { evaluationId } = lastUnknown;
      queueCalendarEvent({
        name: "recall_eligibility",
        properties: { evaluationId, policyVersion: "v1", eligibility: "unknown", complete: false, source: "unknown" },
      }, evaluationId);
    }

    async function load(localTimeZone: string, localToday: string, currentDevice: DeviceIdentity) {
      try {
        if (!online || (await waitForLocalData(listCurrentOutbox())).length > 0) {
          markUnknown();
          return;
        }
        if (!current()) return;
        const cached = lastRecall?.key === key && lastRecall.revision === revision ? lastRecall.result : null;
        const evaluation = cached ?? await readRecallEvaluation(localTimeZone, localToday, currentDevice, controller.signal);
        if (!current()) return;
        if (!evaluation) {
          markUnknown();
          return;
        }
        if (evaluation.candidate) {
          const record = evaluation.candidate.record;
          await waitForLocalData(upsertLogsLocal([record], currentDevice.userId, currentDevice.deviceId));
          const local = await waitForLocalData(getTitleLogLocal(record.title.id, record.id));
          if (!local || local.status !== "DONE" || local.watchedAt !== record.watchedAt ||
            local.syncStatus !== "synced" || (local.updatedAt && record.updatedAt &&
              Date.parse(local.updatedAt) !== Date.parse(record.updatedAt))) {
            markUnknown();
            return;
          }
        }
        if (!current() || !navigator.onLine) return;
        if ((await waitForLocalData(listCurrentOutbox())).length > 0) {
          markUnknown();
          return;
        }
        if (!current()) return;
        if (!cached) lastRecall = { key, revision, result: evaluation };
        lastUnknown = null;
        queueCalendarEvent({
          name: "recall_eligibility",
          properties: {
            evaluationId: evaluation.evaluationId, policyVersion: evaluation.policyVersion,
            eligibility: evaluation.eligibility, source: "server", complete: true,
          },
        }, evaluation.evaluationId);
        if (evaluation.candidate &&
          !dismissedRecords(userId, evaluation.weekStart).includes(evaluation.candidate.record.id)) {
          setView({ key, evaluation });
        }
      } catch {
        markUnknown();
      }
    }

    void load(timeZone, today, device);
    return () => controller.abort();
  }, [active, attempt, key, online, scope, timeZone, today]);

  const evaluation = active && online && view?.key === key ? view.evaluation : null;
  const record = evaluation?.candidate?.record;
  const dismissKey = record && evaluation ? `${key}:${evaluation.weekStart}:${record.id}` : null;
  const dismiss = () => {
    if (!record || !evaluation || dismissKey === null || getLocalRecordScopeKey() !== scope) return;
    const device = getDeviceIdentity();
    if (!device) return;
    setDismissed(dismissKey);
    try {
      const ids = new Set(dismissedRecords(device.userId, evaluation.weekStart));
      ids.add(record.id);
      localStorage.setItem(DISMISS_PREFIX + device.userId, JSON.stringify({
        weekStart: evaluation.weekStart, ids: Array.from(ids),
      }));
    } catch {
      // Keep the dismissal for this view even if storage is unavailable.
    }
  };

  return { evaluation: dismissKey && dismissed !== dismissKey ? evaluation : null, dismiss };
}
