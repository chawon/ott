import { db } from "@/lib/db";
import { waitForLocalData } from "@/lib/localDataDeadline";
import {
  clearUserProfileState, getDeviceId, getPairingCode, getUserId, isDeviceDisconnectPending, isLocalRecordCacheProtected,
  resumeLocalDeviceDisconnect, setDeviceId, setPairingCode, setUserId,
} from "@/lib/localStore";

import { browserIdentity, browserSession, type BrowserIdentity } from "./approvalContract";
import { currentBrowserIdentity, lastApprovedAiBrowser } from "./browserOnboarding";
import {
  isCodeLinkedDevice, isIntendedFirstRecordDevice, rememberCodeLinkedDevice, sameBrowserDevice,
} from "./firstRecordScope";

type ConnectionCheck =
  | { state: "ready" | "paired_by_code"; identity: BrowserIdentity }
  | { state: "device_revoked"; canRecover: boolean }
  | { state: "check_failed" | "other_browser_empty" | "other_browser_has_records" };
type PairResult =
  | { state: "paired_by_code"; identity: BrowserIdentity }
  | { state: "invalid" | "mismatch" | "changed" | "cleanup_failed" | "unavailable" };

const pendingCleanupKey = "watchlog.aiFirstRecordPendingUnlink.v1";

function storedBrowserState() {
  return JSON.stringify([
    getUserId(), getDeviceId(), getPairingCode(), lastApprovedAiBrowser(), isDeviceDisconnectPending(),
  ]);
}

async function hasLocalChanges() {
  const [logs, outbox, preserved] = await Promise.all([
    db.logs.count(), db.outbox.count(), db.detachedRecords.count(),
  ]);
  return logs > 0 || outbox > 0 || preserved > 0;
}

function request(path: string, identity?: BrowserIdentity, init?: RequestInit) {
  const headers = new Headers(init?.headers);
  if (identity) {
    headers.set("X-User-Id", identity.userId);
    headers.set("X-Device-Id", identity.deviceId);
  }
  return fetch(`/api${path}`, {
    ...init, headers, cache: "no-store", signal: AbortSignal.timeout(12_000),
  });
}

async function activeDevice(identity: BrowserIdentity) {
  const response = await request("/auth/devices", identity);
  if (response.status === 401 || response.status === 403) return false;
  if (!response.ok) throw new Error("device_check_failed");
  const devices: unknown = await response.json();
  if (!Array.isArray(devices) || devices.some((device) => typeof device?.id !== "string")) {
    throw new Error("device_check_failed");
  }
  return devices.some((device) => device.id === identity.deviceId);
}

async function serverHasRecord(identity: BrowserIdentity) {
  const response = await request("/logs/page?limit=1", identity);
  if (response.status === 401) return false;
  if (!response.ok) throw new Error("timeline_check_failed");
  const page = await response.json();
  if (!Array.isArray(page?.items)) throw new Error("timeline_check_failed");
  return page.items.length > 0;
}

export async function checkAiFirstRecordBrowser(): Promise<ConnectionCheck> {
  try {
    await resumeLocalDeviceDisconnect();
    if (isLocalRecordCacheProtected()) return { state: "check_failed" };
    const before = storedBrowserState();
    const identity = currentBrowserIdentity();
    const approved = lastApprovedAiBrowser();
    const unchanged = () => storedBrowserState() === before;
    if (identity && sameBrowserDevice(identity, approved) && await activeDevice(identity)) {
      await waitForLocalData(hasLocalChanges());
      return unchanged() ? { state: "ready", identity } : { state: "check_failed" };
    }

    if (identity && isCodeLinkedDevice(identity) && await activeDevice(identity)) {
      await waitForLocalData(hasLocalChanges());
      return unchanged() ? { state: "paired_by_code", identity } : { state: "check_failed" };
    }

    const hasData = await waitForLocalData(hasLocalChanges());
    if (!unchanged()) return { state: "check_failed" };
    if (approved && (!identity || sameBrowserDevice(identity, approved))) {
      return { state: "device_revoked", canRecover: !hasData };
    }
    if (hasData) return { state: "other_browser_has_records" };
    if (!identity && (getUserId() || getDeviceId())) return { state: "check_failed" };
    if (identity && await serverHasRecord(identity)) {
      return unchanged() ? { state: "other_browser_has_records" } : { state: "check_failed" };
    }
    if (!unchanged()) return { state: "check_failed" };
    const hasNewData = await waitForLocalData(hasLocalChanges());
    if (!unchanged()) return { state: "check_failed" };
    return { state: hasNewData ? "other_browser_has_records" : "other_browser_empty" };
  } catch {
    return { state: "check_failed" };
  }
}

async function discardNewDevice(identity: BrowserIdentity) {
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      if (sameBrowserDevice(identity, currentBrowserIdentity())) return false;
      const removed = await request(`/auth/devices/${identity.deviceId}`, identity, { method: "DELETE" });
      if ((removed.ok || removed.status === 401) && !(await activeDevice(identity))) return true;
    } catch {
      // Retry the same device only, including after a lost response.
    }
  }
  return false;
}

async function clearPendingUnlink() {
  const pending = sessionStorage.getItem(pendingCleanupKey);
  if (!pending) return true;
  const parsed = browserIdentity.safeParse(JSON.parse(pending));
  if (parsed.success && !(await discardNewDevice(parsed.data))) return false;
  sessionStorage.removeItem(pendingCleanupKey);
  return true;
}

export async function pairAiFirstRecord(codeInput: string, isRequested: () => boolean): Promise<PairResult> {
  const code = codeInput.trim().toUpperCase();
  if (!/^[A-Z0-9]{8}$/.test(code)) return { state: "invalid" };

  async function connect(): Promise<PairResult> {
    let newDevice: BrowserIdentity | undefined;
    let failure: "mismatch" | "changed" | "unavailable" = "unavailable";
    try {
      if (!(await clearPendingUnlink())) return { state: "cleanup_failed" };
      await resumeLocalDeviceDisconnect();
      const before = storedBrowserState();
      const approval = lastApprovedAiBrowser();
      const source = currentBrowserIdentity();
      const eligibility = await checkAiFirstRecordBrowser();
      if (eligibility.state === "check_failed") return { state: "unavailable" };
      if (!isRequested() || storedBrowserState() !== before || (
        eligibility.state !== "other_browser_empty" &&
        !(eligibility.state === "device_revoked" && eligibility.canRecover)
      )) return { state: "changed" };

      const response = await request("/auth/pair", undefined, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ code }),
      });
      if (!response.ok) {
        return { state: response.status === 400 || response.status === 404 ? "invalid" : "unavailable" };
      }
      const session = browserSession.parse(await response.json());
      newDevice = { userId: session.userId, deviceId: session.deviceId };

      if (approval && approval.userId !== session.userId) {
        failure = "mismatch";
      } else if (storedBrowserState() !== before || (source &&
        !sameBrowserDevice(source, approval) && await serverHasRecord(source))) {
        failure = "changed";
      } else {
        const hasData = await waitForLocalData(db.transaction(
          "rw", [db.logs, db.outbox, db.detachedRecords], hasLocalChanges,
        ));
        if (!hasData && isRequested() && storedBrowserState() === before) {
          clearUserProfileState();
          setDeviceId(session.deviceId);
          setPairingCode(session.pairingCode);
          setUserId(session.userId);
          window.dispatchEvent(new Event("auth:changed"));
          rememberCodeLinkedDevice(newDevice);
          return { state: "paired_by_code", identity: newDevice };
        }
        failure = "changed";
      }
    } catch {
      // The browser's original session stays usable if enrollment fails.
    }

    if (newDevice) {
      if (!(await discardNewDevice(newDevice))) {
        sessionStorage.setItem(pendingCleanupKey, JSON.stringify(newDevice));
        return { state: "cleanup_failed" };
      }
    }
    return { state: failure };
  }

  return navigator.locks ? navigator.locks.request("ottline-ai-onboarding", connect) : connect();
}

export async function confirmFirstRecordDevice(identity: BrowserIdentity) {
  const attached = () => !isLocalRecordCacheProtected() && sameBrowserDevice(identity, currentBrowserIdentity());
  if (!attached() || !(await activeDevice(identity))) return false;
  await waitForLocalData(hasLocalChanges());
  return attached();
}

export async function confirmFirstRecordComposer() {
  const identity = currentBrowserIdentity();
  if (!identity || !isIntendedFirstRecordDevice(identity)) return;
  if (await confirmFirstRecordDevice(identity) && isIntendedFirstRecordDevice(identity)) {
    return identity;
  }
}
