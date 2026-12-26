import { currentAiFirstRecordScope, isIntendedFirstRecordDevice } from "./ai/firstRecordScope";
import { ensureAuth } from "./auth"; // Import migration-aware auth
import {
  AUTH_RECOVERY_STORAGE_KEY,
  shouldAttemptAuthRecovery,
  shouldResetLocalAuth,
} from "./client-recovery.mjs";
import {
  type DeviceIdentity,
  disconnectLocalDevice,
  getDeviceId,
  getUserId,
  isCurrentDevice,
  isDeviceDisconnectPending,
  subscribeToDeviceChanges,
} from "./localStore";

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly code?: string,
  ) {
    super(`API ${status}: ${message}`);
    this.name = "ApiError";
  }
}

function shouldReloadAfterAuthReset() {
  if (typeof window === "undefined") return false;
  const now = Date.now();
  try {
    const previousAttempt = window.sessionStorage.getItem(
      AUTH_RECOVERY_STORAGE_KEY,
    );
    if (!shouldAttemptAuthRecovery(previousAttempt, now)) return false;
    window.sessionStorage.setItem(AUTH_RECOVERY_STORAGE_KEY, String(now));
  } catch {
    // Without a cross-reload guard, staying on the current page is safer.
    return false;
  }
  return true;
}

const DEVICE_REQUEST_TIMEOUT_MS = 20_000;

function buildHeaders(init?: RequestInit, identity?: DeviceIdentity) {
  const headers = new Headers(init?.headers ?? {});
  const hasBody = init?.body !== undefined && init?.body !== null;
  const isFormData =
    typeof FormData !== "undefined" && init?.body instanceof FormData;
  if (hasBody && !isFormData && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }

  const userId = identity?.userId ?? getUserId();
  const deviceId = identity?.deviceId ?? getDeviceId();
  if (userId) headers.set("X-User-Id", userId);
  if (deviceId) headers.set("X-Device-Id", deviceId);

  // Add current locale to Accept-Language header
  if (typeof document !== "undefined" && document.documentElement.lang) {
    headers.set("Accept-Language", document.documentElement.lang);
  }

  if (
    typeof window !== "undefined" &&
    window.location.hostname.endsWith(".ngrok-free.dev") &&
    !headers.has("ngrok-skip-browser-warning")
  ) {
    headers.set("ngrok-skip-browser-warning", "true");
  }

  return headers;
}

async function request<T>(
  path: string,
  init?: RequestInit,
  identity?: DeviceIdentity,
  handleRevocation = true,
): Promise<T> {
  const aiFirstRecordScope = currentAiFirstRecordScope();
  const headers = buildHeaders(init, identity);
  const userId = headers.get("X-User-Id");
  const deviceId = headers.get("X-Device-Id");
  const device = userId && deviceId ? { userId, deviceId } : null;
  function requireCurrentDevice() {
    if (device && (!isCurrentDevice(device) || isDeviceDisconnectPending()))
      throw new Error("The active device changed during the request");
  }
  requireCurrentDevice();
  const res = await fetch(`/api${path}`, {
    ...init,
    headers,
    cache: "no-store",
  });
  requireCurrentDevice();

  if (!res.ok) {
    const shouldResetAuth = shouldResetLocalAuth(
      res.status,
      headers.has("X-User-Id"),
      headers.has("X-Device-Id"),
    );
    if (
      shouldResetAuth && handleRevocation && device &&
      !aiFirstRecordScope && !currentAiFirstRecordScope()
    ) {
      if (
        (await disconnectLocalDevice(device)) &&
        !getDeviceId() &&
        shouldReloadAfterAuthReset()
      )
        window.location.reload();
      throw new Error("Device access has been revoked");
    }
    let msg = res.statusText;
    let code: string | undefined;
    try {
      const body = await res.json();
      msg = body?.message ?? JSON.stringify(body);
      if (typeof body?.code === "string") code = body.code;
    } catch {
      const text = await res.text().catch(() => "");
      if (text) msg = text;
    }
    throw new ApiError(res.status, msg, code);
  }
  const text = await res.text();
  requireCurrentDevice();
  if (!text) return null as T;
  return JSON.parse(text) as T;
}

async function requestForDevice<T>(
  path: string,
  device: DeviceIdentity,
  init: RequestInit | undefined,
  handleRevocation: boolean,
) {
  const controller = new AbortController();
  const abort = () => controller.abort();
  const parent = init?.signal;
  if (parent?.aborted) abort();
  parent?.addEventListener("abort", abort, { once: true });
  const unsubscribe = subscribeToDeviceChanges(() => {
    if (!isCurrentDevice(device) || isDeviceDisconnectPending()) abort();
  });
  const timeout = setTimeout(abort, DEVICE_REQUEST_TIMEOUT_MS);
  try {
    return await request<T>(
      path,
      { ...init, signal: controller.signal },
      device,
      handleRevocation,
    );
  } finally {
    parent?.removeEventListener("abort", abort);
    unsubscribe();
    clearTimeout(timeout);
  }
}

export function apiForDevice<T>(
  path: string,
  device: DeviceIdentity,
  init?: RequestInit,
) {
  return requestForDevice<T>(path, device, init, true);
}

// A background sync must retain unsent records on a failed request. Use the
// same authenticated device for the push and its conflict read, even across pairing.
export function apiForSync<T>(
  path: string,
  identity: DeviceIdentity,
  init?: RequestInit,
): Promise<T> {
  return requestForDevice<T>(path, identity, init, false);
}

// Now delegating to migration-aware ensureAuth in auth.ts
export async function ensureAuthIds(options?: { register?: boolean }) {
  if (currentAiFirstRecordScope() === "composer" && !isDeviceDisconnectPending()) {
    const userId = getUserId();
    const deviceId = getDeviceId();
    if (userId && deviceId && isIntendedFirstRecordDevice({ userId, deviceId })) {
      return { userId, deviceId };
    }
  }
  const auth = await ensureAuth();
  if (!auth && options?.register) {
    throw new Error("Failed to ensure authentication");
  }
  return {
    userId: auth?.userId ?? null,
    deviceId: auth?.deviceId ?? null,
  };
}

export async function api<T>(path: string, init?: RequestInit): Promise<T> {
  return request<T>(path, init);
}

export async function apiWithAuth<T>(
  path: string,
  init?: RequestInit,
): Promise<T> {
  const { userId, deviceId } = await ensureAuthIds({ register: true });
  if (!userId || !deviceId) {
    throw new Error("API auth required: missing user identity");
  }
  return request<T>(path, init, { userId, deviceId });
}
