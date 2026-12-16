import { liveQuery } from "dexie";
import { useEffect, useState } from "react";
import { db } from "./db";
import { listAllLogsLocal } from "./localStore";
import {
  classifyRecordState,
  getRecordScope,
  type RecordState,
} from "./recordState";
import type { WatchLog } from "./types";

type Scope = ReturnType<typeof getRecordScope>;
type Snapshot = { state: RecordState; logs: WatchLog[]; paired: boolean };
const initial: Snapshot = { state: "loading", logs: [], paired: false };
const scopeEvents = ["auth:changed", "auth:revoked", "storage"];

function sameIdentity(current: Scope, previous: Scope | undefined) {
  return (
    previous !== undefined &&
    current.userId === previous.userId &&
    current.deviceId === previous.deviceId
  );
}

function sameScope(current: Scope, previous: Scope | undefined) {
  return (
    previous &&
    sameIdentity(current, previous) &&
    current.paired === previous.paired &&
    current.canConfirmEmpty === previous.canConfirmEmpty
  );
}

export function useHomeRecords() {
  const [snapshot, setSnapshot] = useState(initial);

  useEffect(() => {
    let scope: Scope | undefined;
    let subscription: { unsubscribe: () => void } | undefined;

    function observeLogs(refresh = false) {
      const next = getRecordScope();
      if (!refresh && sameScope(next, scope)) return;
      if (!sameIdentity(next, scope)) setSnapshot(initial);
      else if (!next.canConfirmEmpty) {
        setSnapshot((current) =>
          current.state === "empty" ? initial : current,
        );
      }
      scope = next;
      subscription?.unsubscribe();
      // An explicit read transaction observes committed rows and bypasses the optimistic query cache.
      subscription = liveQuery(() =>
        db.transaction("r", db.logs, listAllLogsLocal),
      ).subscribe({
        next(logs) {
          if (!sameScope(getRecordScope(), next)) {
            observeLogs();
            return;
          }
          setSnapshot({
            state: classifyRecordState(logs.length, next.canConfirmEmpty),
            paired: next.paired,
            logs,
          });
        },
        error() {
          scope = undefined;
        },
      });
    }

    const refreshScope = () => observeLogs();
    const refreshAfterSync = () => observeLogs(true);
    for (const event of scopeEvents)
      window.addEventListener(event, refreshScope);
    window.addEventListener("sync:updated", refreshAfterSync);
    observeLogs();
    return () => {
      for (const event of scopeEvents)
        window.removeEventListener(event, refreshScope);
      window.removeEventListener("sync:updated", refreshAfterSync);
      subscription?.unsubscribe();
    };
  }, []);

  return snapshot;
}
