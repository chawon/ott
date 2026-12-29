import { currentAiFirstRecordScope, isIntendedFirstRecordDevice } from "./ai/firstRecordScope";
import { trackEvent } from "./analytics";
import { LocalDataUnavailable, waitForLocalData } from "./localDataDeadline";
import {
  clearUserProfileState,
  getDeviceId,
  getPairingCode,
  getUserId,
  hasDetachedWork,
  hasRecoveryFor,
  isCurrentDevice,
  isDeviceDisconnectPending,
  restoreDetachedRecords,
  resumeLocalDeviceDisconnect,
  setDeviceId,
  setPairingCode,
  setUserId,
  transferPairedAccount,
} from "./localStore";

export type AuthInfo = {
  userId: string;
  deviceId: string;
  pairingCode: string;
};

export async function ensureAuth(): Promise<AuthInfo | null> {
  if (isDeviceDisconnectPending()) return null;
  const userId = getUserId();
  const deviceId = getDeviceId();
  const pairingCode = getPairingCode();

  const firstRecordScope = currentAiFirstRecordScope();
  if (firstRecordScope && (firstRecordScope !== "composer" || !userId || !deviceId ||
    !isIntendedFirstRecordDevice({ userId, deviceId }))) return null;

  if (userId && deviceId) {
    return { userId, deviceId, pairingCode: pairingCode ?? "" };
  }

  if (firstRecordScope) return null;

  // Fallback to registration (Silent migration is no longer possible via iframe)
  try {
    if (await waitForLocalData(hasDetachedWork()) || getUserId() || getDeviceId() ||
      isDeviceDisconnectPending() || currentAiFirstRecordScope()) return null;
    const res = await fetch("/api/auth/register", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({}), // Explicit empty body for some proxy/server setups
    });
    if (!res.ok) {
      const errorText = await res.text().catch(() => "Unknown error");
      throw new Error(
        `Registration failed with status ${res.status}: ${errorText}`,
      );
    }
    const body = (await res.json()) as AuthInfo;
    if (
      getUserId() !== userId ||
      getDeviceId() !== deviceId ||
      isDeviceDisconnectPending() ||
      currentAiFirstRecordScope()
    )
      return null;

    clearUserProfileState();
    setUserId(body.userId);
    setDeviceId(body.deviceId);
    setPairingCode(body.pairingCode);
    if (typeof window !== "undefined") {
      window.dispatchEvent(new CustomEvent("auth:changed"));
    }
    await trackEvent("login_success", { method: "register" });
    return body;
  } catch (e) {
    if (!(e instanceof LocalDataUnavailable)) console.error("[Auth] Registration failed:", e);
    return null;
  }
}

export class RecoveryAccountMismatch extends Error {}

export async function pairWithCode(code: string): Promise<AuthInfo> {
  await resumeLocalDeviceDisconnect();
  if (isDeviceDisconnectPending()) throw new LocalDataUnavailable();
  const oldUserId = getUserId();
  const oldDeviceId = getDeviceId();
  // The guided account page can reconnect the detached account without merging.
  const guided = currentAiFirstRecordScope() === "account";
  if (oldUserId && guided) throw new Error("Pairing failed");
  const recoveredAccount = oldUserId && await waitForLocalData(hasRecoveryFor(oldUserId));
  const detached = !oldUserId && await waitForLocalData(hasDetachedWork());
  if (oldUserId !== getUserId() || oldDeviceId !== getDeviceId() ||
    isDeviceDisconnectPending()) throw new LocalDataUnavailable();
  const res = await fetch("/api/auth/pair", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ code, ...(oldUserId && !recoveredAccount ? { oldUserId } : {}) }),
  });
  if (!res.ok) throw new Error("Pairing failed");
  const body = (await res.json()) as AuthInfo;

  const checkSource = () => {
    if (
      getUserId() !== oldUserId ||
      getDeviceId() !== oldDeviceId ||
      isDeviceDisconnectPending()
    )
      throw new Error("The active account changed during pairing");
  };
  if ((recoveredAccount && body.userId !== oldUserId) ||
    (guided && detached && !(await waitForLocalData(hasDetachedWork(body.userId))))) {
    if (!isCurrentDevice(body)) {
      await fetch(`/api/auth/devices/${encodeURIComponent(body.deviceId)}`, {
        method: "DELETE", signal: AbortSignal.timeout(5_000),
        headers: { "X-User-Id": body.userId, "X-Device-Id": body.deviceId },
      });
    }
    throw new RecoveryAccountMismatch();
  }
  checkSource();
  if (!recoveredAccount) await transferPairedAccount(oldUserId, body.userId, checkSource);
  checkSource();
  clearUserProfileState();
  setUserId(body.userId);
  setDeviceId(body.deviceId);
  setPairingCode(body.pairingCode);
  if (typeof window !== "undefined") {
    window.dispatchEvent(new CustomEvent("auth:changed"));
  }
  await restoreDetachedRecords(body).catch(() => {
    // An active account can retry local restoration through its next sync.
  });
  await trackEvent("login_success", { method: "pair" });
  return body;
}
