import { CHATGPT_BACKEND_ORIGIN } from "@/lib/chatgpt/config";

import type { AuthorizationRequest, BrowserIdentity } from "./approvalContract";

export type ApprovalConnector = "ai" | "chatgpt";

function apiHeaders(identity?: BrowserIdentity, userAgent?: string | null) {
  const headers = new Headers({ Accept: "application/json" });
  if (identity) {
    headers.set("X-User-Id", identity.userId);
    headers.set("X-Device-Id", identity.deviceId);
  }
  if (userAgent) headers.set("User-Agent", userAgent);
  return headers;
}

export function authorizationParams(authorization: AuthorizationRequest) {
  const params = new URLSearchParams();
  for (const [name, value] of Object.entries(authorization)) {
    if (value !== undefined) params.set(name, value);
  }
  return params;
}

export function prepareAiApproval(
  authorization: AuthorizationRequest,
  identity?: BrowserIdentity,
  userAgent?: string | null,
  connector: ApprovalConnector = "ai",
) {
  const url = new URL(
    `/oauth/${connector}/authorize/prepare`,
    CHATGPT_BACKEND_ORIGIN,
  );
  url.search = authorizationParams(authorization).toString();
  return fetch(url, {
    headers: apiHeaders(identity, userAgent),
    cache: "no-store",
    redirect: "error",
  });
}

export function decideAiApproval(
  params: URLSearchParams,
  identity?: BrowserIdentity,
  userAgent?: string | null,
  connector: ApprovalConnector = "ai",
) {
  return fetch(
    new URL(`/oauth/${connector}/authorize/decision`, CHATGPT_BACKEND_ORIGIN),
    {
      method: "POST",
      headers: apiHeaders(identity, userAgent),
      body: params,
      cache: "no-store",
      redirect: "manual",
    },
  );
}

export function prepareAiBrowser(
  authorization: AuthorizationRequest,
  onboarding: object,
  key: string,
  userAgent?: string | null,
  connector: ApprovalConnector = "ai",
) {
  const headers = apiHeaders(undefined, userAgent);
  headers.set("Content-Type", "application/json");
  headers.set("Idempotency-Key", key);
  const path =
    connector === "chatgpt"
      ? "/oauth/chatgpt/authorize/onboarding"
      : "/oauth/ai/onboarding";
  return fetch(new URL(path, CHATGPT_BACKEND_ORIGIN), {
    method: "POST",
    headers,
    body: JSON.stringify({ authorization, ...onboarding }),
    cache: "no-store",
    redirect: "error",
  });
}

export function validatedAiCallback(
  location: string | null,
  authorization: AuthorizationRequest,
) {
  if (!location) return null;
  const target = new URL(location);
  const registered = new URL(authorization.redirect_uri);
  if (
    target.origin !== registered.origin ||
    target.pathname !== registered.pathname ||
    target.username ||
    target.password ||
    target.hash !== registered.hash
  )
    return null;
  for (const name of new Set(registered.searchParams.keys())) {
    if (
      JSON.stringify(target.searchParams.getAll(name)) !==
      JSON.stringify(registered.searchParams.getAll(name))
    )
      return null;
  }
  return target.href;
}
