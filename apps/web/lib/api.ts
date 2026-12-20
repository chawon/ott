import { currentAiFirstRecordScope, isIntendedFirstRecordDevice } from "./ai/firstRecordScope";
import { ensureAuth } from "./auth"; // Import migration-aware auth
import {
  AUTH_RECOVERY_STORAGE_KEY,
  shouldAttemptAuthRecovery,
  shouldResetLocalAuth,
} from "./client-recovery.mjs";
import { getDeviceId, getUserId, resetLocalState } from "./localStore";

let authRevocationInProgress = false;

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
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

type SyncIdentity = { userId: string; deviceId: string };

function buildHeaders(init?: RequestInit, identity?: SyncIdentity) {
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
  syncIdentity?: SyncIdentity,
): Promise<T> {
  const headers = buildHeaders(init, syncIdentity);
  const aiFirstRecordScope = currentAiFirstRecordScope();
  const res = await fetch(`/api${path}`, {
    ...init,
    headers,
    cache: "no-store",
  });

  if (!res.ok) {
    const shouldResetAuth = shouldResetLocalAuth(
      res.status,
      headers.has("X-User-Id"),
      headers.has("X-Device-Id"),
    );
    if (shouldResetAuth && !syncIdentity && !aiFirstRecordScope && !currentAiFirstRecordScope()) {
      if (!authRevocationInProgress) {
        authRevocationInProgress = true;
        await resetLocalState();
        if (typeof window !== "undefined") {
          window.dispatchEvent(new CustomEvent("auth:revoked"));
          if (shouldReloadAfterAuthReset()) {
            window.location.reload();
          }
        }
      }
      throw new Error("Device access has been revoked");
    }
    let msg = res.statusText;
    try {
      const body = await res.json();
      msg = body?.message ?? JSON.stringify(body);
    } catch {
      const text = await res.text().catch(() => "");
      if (text) msg = text;
    }
    throw new ApiError(res.status, msg);
  }
  const text = await res.text();
  if (!text) return null as T;
  return JSON.parse(text) as T;
}

// A background sync must retain unsent records on a failed request. Use the
// same authenticated device for the push and its conflict read, even across pairing.
export function apiForSync<T>(
  path: string,
  identity: SyncIdentity,
  init?: RequestInit,
): Promise<T> {
  return request<T>(path, init, identity);
}

// Now delegating to migration-aware ensureAuth in auth.ts
export async function ensureAuthIds(options?: { register?: boolean }) {
  if (currentAiFirstRecordScope() === "composer") {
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
  const { userId } = await ensureAuthIds({ register: true });
  if (!userId) {
    throw new Error("API auth required: missing user identity");
  }
  return request<T>(path, init);
}
