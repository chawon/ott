import { ApiError, apiForSync } from "../api";
import { db } from "../db";
import { getDeviceId, getUserId } from "../localStore";
import type { WatchLog } from "../types";
import { safeUUID } from "../utils";
import {
  eligibleForTicket,
  issuedTicket,
  publicTicketHash,
  type TicketOptions,
  ticketCode,
  ticketList,
  ticketSnapshot,
} from "./model";

const endpoint = "/api/story-tickets";
type Identity = { userId: string; deviceId: string };
export type TicketProblem =
  | "connect"
  | "sync"
  | "changed"
  | "limit"
  | "closed"
  | "requestError";

export class TicketRequestError extends Error {
  constructor(
    readonly problem: TicketProblem,
    readonly retrySameIssue = false,
  ) {
    super(problem);
  }
}

function currentIdentity(): Identity {
  const userId = getUserId();
  const deviceId = getDeviceId();
  if (!userId || !deviceId || !navigator.onLine)
    throw new TicketRequestError("connect");
  return { userId, deviceId };
}

function assertSameOwner(identity: Identity) {
  if (getUserId() !== identity.userId || getDeviceId() !== identity.deviceId) {
    throw new TicketRequestError("connect");
  }
}

async function ownerRequest(
  path: string,
  identity: Identity,
  init?: RequestInit,
) {
  assertSameOwner(identity);
  const response = await fetch(`${endpoint}${path}`, {
    ...init,
    cache: "no-store",
    credentials: "omit",
    redirect: "error",
    headers: {
      "Content-Type": "application/json",
      "X-User-Id": identity.userId,
      "X-Device-Id": identity.deviceId,
      ...init?.headers,
    },
  });
  assertSameOwner(identity);
  return response;
}

export async function readSourceRecord(log: WatchLog, signal: AbortSignal) {
  const identity = currentIdentity();
  const local = await db.logs.get(log.id);
  if (
    local?.deletedAt ||
    (local ?? log).syncStatus === "pending" ||
    (local ?? log).syncStatus === "failed"
  )
    throw new TicketRequestError("sync");

  try {
    const query = new URLSearchParams({
      titleId: (local ?? log).title.id,
      sort: "history",
      limit: "100",
    });
    let result: WatchLog | undefined;
    for (;;) {
      const page = await apiForSync<{
        items: WatchLog[];
        nextCursor?: string | null;
      }>(`/logs/page?${query}`, identity, { signal });
      assertSameOwner(identity);
      result = page.items.find(({ id }) => id === log.id);
      if (result || !page.nextCursor) break;
      query.set("cursor", page.nextCursor);
    }
    if (!result?.updatedAt) throw new TicketRequestError("sync");
    if (!eligibleForTicket(result)) throw new TicketRequestError("changed");
    return { log: result, version: result.updatedAt, identity };
  } catch (error) {
    if (error instanceof ApiError && error.status === 401)
      throw new TicketRequestError("connect");
    throw error;
  }
}

type TicketSource = Awaited<ReturnType<typeof readSourceRecord>>;
const pendingIssues = new Map<string, string>();

async function issueKey(body: string, identity: Identity) {
  const fingerprint = await publicTicketHash(
    JSON.stringify([identity.userId, body]),
  );
  const storageKey =
    fingerprint && `ottline.pending-story-ticket.${fingerprint}`;
  const sessionKey = storageKey ?? body;
  let key = pendingIssues.get(sessionKey);
  try {
    if (storageKey) key ??= localStorage.getItem(storageKey) ?? undefined;
  } catch {}
  key ??= safeUUID();
  pendingIssues.set(sessionKey, key);
  try {
    if (storageKey) localStorage.setItem(storageKey, key);
  } catch {}
  return {
    key,
    clear() {
      pendingIssues.delete(sessionKey);
      try {
        if (storageKey && localStorage.getItem(storageKey) === key)
          localStorage.removeItem(storageKey);
      } catch {}
    },
  };
}

export async function issueStoryTicket(
  source: TicketSource,
  options: TicketOptions,
) {
  assertSameOwner(source.identity);
  const body = JSON.stringify({
    logId: source.log.id,
    sourceUpdatedAt: source.version,
    options,
  });
  const attempt = await issueKey(body, source.identity);
  let response: Response;
  try {
    response = await ownerRequest("", source.identity, {
      method: "POST",
      headers: { "Idempotency-Key": attempt.key },
      body,
    });
  } catch (error) {
    if (error instanceof TicketRequestError) throw error;
    throw new TicketRequestError("requestError", true);
  }
  if (response.ok) {
    const result = issuedTicket.safeParse(
      await response.json().catch(() => null),
    );
    if (!result.success) throw new TicketRequestError("requestError", true);
    attempt.clear();
    return result.data;
  }

  // Transport and server failures can follow a committed write. Keep its key.
  if (response.status >= 500)
    throw new TicketRequestError("requestError", true);
  attempt.clear();
  const problem: Record<number, TicketProblem> = {
    401: "connect",
    404: "sync",
    409: "changed",
    410: "closed",
    429: "limit",
  };
  throw new TicketRequestError(problem[response.status] ?? "requestError");
}

export async function listStoryTickets(
  logId: string | undefined,
  cursor?: string,
  signal?: AbortSignal,
) {
  const query = new URLSearchParams();
  if (logId) query.set("logId", logId);
  if (cursor) query.set("cursor", cursor);
  const response = await ownerRequest(`?${query}`, currentIdentity(), {
    signal,
  });
  if (response.status === 401) throw new TicketRequestError("connect");
  if (!response.ok) throw new TicketRequestError("requestError");
  return ticketList.parse(await response.json());
}

export async function closeStoryTicket(code: string) {
  const response = await ownerRequest(
    `/${ticketCode.parse(code)}`,
    currentIdentity(),
    { method: "DELETE" },
  );
  if (response.ok || response.status === 404 || response.status === 410) return;
  if (response.status === 401) throw new TicketRequestError("connect");
  throw new TicketRequestError("requestError");
}

export async function readStoryTicket(code: string, signal: AbortSignal) {
  if (!ticketCode.safeParse(code).success) return null;
  const response = await fetch(`${endpoint}/${code}`, {
    cache: "no-store",
    credentials: "omit",
    redirect: "error",
    referrerPolicy: "no-referrer",
    signal,
  });
  if (response.status === 404 || response.status === 410) return null;
  if (!response.ok) throw new TicketRequestError("requestError");
  return ticketSnapshot.parse(await response.json());
}
