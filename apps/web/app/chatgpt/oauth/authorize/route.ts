import { z } from "zod";

import { validatedAiCallback } from "@/lib/ai/approvalBackend";
import { authorizationRequest } from "@/lib/ai/approvalContract";
import { CHATGPT_BACKEND_ORIGIN } from "@/lib/chatgpt/config";
import { type ChatGptLocale, resolveChatGptLocale } from "@/lib/chatgpt/copy";

import { renderApprovalPage } from "./approvalPage";

export const runtime = "nodejs";

const oauthFields = [
  "client_id",
  "redirect_uri",
  "response_type",
  "code_challenge",
  "code_challenge_method",
  "scope",
  "state",
  "resource",
];
const prepareResult = z.object({
  clientName: z.string(),
  reviewAvailable: z.boolean(),
});
const decisionError = z.object({
  reason: z.string(),
  field: z.string().nullish(),
});

function allowFields(input: URLSearchParams, fields: string[]) {
  const params = new URLSearchParams();
  for (const key of fields) {
    const value = input.get(key);
    if (value !== null) params.set(key, value);
  }
  return params;
}

function securityHeaders(redirectOrigin?: string) {
  const formTargets = ["'self'", redirectOrigin];
  if (redirectOrigin === "https://chatgpt.com") {
    // The registered ChatGPT callback can return the approval popup to the developer portal.
    formTargets.push("https://platform.openai.com");
  }
  return new Headers({
    "Cache-Control": "no-store",
    "Referrer-Policy": "no-referrer",
    "X-Robots-Tag": "noindex, nofollow",
    "X-Frame-Options": "DENY",
    "X-Content-Type-Options": "nosniff",
    "Content-Security-Policy": [
      "default-src 'none'",
      "script-src 'self'",
      "connect-src 'self'",
      "style-src 'self'",
      "font-src 'self'",
      "img-src 'self'",
      "base-uri 'none'",
      "frame-ancestors 'none'",
      `form-action ${formTargets.filter(Boolean).join(" ")}`,
    ].join("; "),
  });
}

function approvalResponse(
  locale: ChatGptLocale,
  page: Parameters<typeof renderApprovalPage>[1],
  status: number,
  redirectOrigin?: string,
) {
  const headers = securityHeaders(redirectOrigin);
  headers.set("Content-Type", "text/html; charset=utf-8");
  headers.set("Content-Language", locale);
  return new Response(renderApprovalPage(locale, page), { status, headers });
}

async function authorizeApi(
  step: "prepare" | "decision",
  params: URLSearchParams,
  locale: ChatGptLocale,
  userAgent: string | null,
) {
  const url = new URL(
    `/oauth/chatgpt/authorize/${step}`,
    CHATGPT_BACKEND_ORIGIN,
  );
  const headers = new Headers({
    Accept: "application/json",
    "Accept-Language": locale,
  });
  if (userAgent) headers.set("User-Agent", userAgent);
  const decision = step === "decision";
  if (!decision) url.search = params.toString();
  return fetch(url, {
    method: decision ? "POST" : "GET",
    body: decision ? params : undefined,
    headers,
    cache: "no-store",
    redirect: "manual",
  });
}

function callbackOrigin(params: URLSearchParams) {
  const url = new URL(params.get("redirect_uri") ?? "");
  if (url.protocol !== "https:" && url.protocol !== "http:") {
    throw new Error("Unexpected OAuth callback protocol");
  }
  return url.origin;
}

async function preparedPage(
  input: URLSearchParams,
  locale: ChatGptLocale,
  userAgent: string | null,
  error?: "codeRequired" | "invalidCode" | "invalidReviewer",
) {
  const params = allowFields(input, oauthFields);
  const upstream = await authorizeApi("prepare", params, locale, userAgent);
  if (upstream.status === 400) {
    return approvalResponse(locale, { error: "invalidRequest" }, 400);
  }
  if (!upstream.ok) throw new Error("Could not validate authorization request");

  const { clientName, reviewAvailable } = prepareResult.parse(
    await upstream.json(),
  );
  const uiLocales = input.get("ui_locales");
  if (uiLocales) params.set("ui_locales", uiLocales);
  return approvalResponse(
    locale,
    { params, clientName, reviewAvailable, error },
    error ? 400 : 200,
    callbackOrigin(params),
  );
}

export async function GET(request: Request) {
  const input = new URL(request.url).searchParams;
  const locale = resolveChatGptLocale(
    request.headers.get("accept-language"),
    input.get("ui_locales"),
  );
  try {
    return await preparedPage(input, locale, request.headers.get("user-agent"));
  } catch {
    return approvalResponse(locale, { error: "unavailable" }, 503);
  }
}

export async function POST(request: Request) {
  const acceptLanguage = request.headers.get("accept-language");
  let locale = resolveChatGptLocale(acceptLanguage);
  try {
    if (
      request.headers.get("content-type")?.split(";")[0].trim() !==
      "application/x-www-form-urlencoded"
    ) {
      return approvalResponse(locale, { error: "invalidRequest" }, 400);
    }
    const input = new URLSearchParams(await request.text());
    locale = resolveChatGptLocale(acceptLanguage, input.get("ui_locales"));
    const userAgent = request.headers.get("user-agent");
    const params = allowFields(input, [
      ...oauthFields,
      "decision",
      "login_method",
    ]);
    const pairingCode = input.get("pairing_code")?.trim().toUpperCase();
    if (params.get("decision") === "approve") {
      if (params.get("login_method") === "review") {
        for (const [name, value] of allowFields(input, [
          "review_username",
          "review_password",
        ])) {
          params.set(name, value);
        }
      } else if (pairingCode !== undefined) {
        params.set("pairing_code", pairingCode);
      }
      if (input.get("include_context") === "true")
        params.set("include_context", "true");
    }
    const upstream = await authorizeApi("decision", params, locale, userAgent);
    if (upstream.status === 303) {
      const authorization = authorizationRequest.parse(
        Object.fromEntries(params),
      );
      const location = validatedAiCallback(
        upstream.headers.get("Location"),
        authorization,
      );
      const origin = callbackOrigin(params);
      if (!location) throw new Error("Unexpected OAuth decision redirect");
      const headers = securityHeaders(origin);
      headers.set("Location", location);
      return new Response(null, { status: 303, headers });
    }
    if (upstream.status !== 400) throw new Error("OAuth decision unavailable");

    const { reason, field } = decisionError.parse(await upstream.json());
    if (
      reason === "invalid_review_credentials" ||
      field === "review_credentials"
    ) {
      return await preparedPage(input, locale, userAgent, "invalidReviewer");
    }
    if (reason === "invalid_pairing_code" || field === "pairing_code") {
      const error = pairingCode ? "invalidCode" : "codeRequired";
      return await preparedPage(input, locale, userAgent, error);
    }
    return approvalResponse(locale, { error: "invalidRequest" }, 400);
  } catch {
    return approvalResponse(locale, { error: "unavailable" }, 503);
  }
}
