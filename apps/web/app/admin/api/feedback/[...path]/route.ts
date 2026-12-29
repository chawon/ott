import { NextResponse } from "next/server";
import { validateAdminMutationRequest } from "@/lib/admin-mutation-request.mjs";
import {
  CloudflareAccessConfigurationError,
  verifyCloudflareAccessRequest,
} from "@/lib/cloudflare-access.mjs";
import { isFeedbackThreadId } from "@/lib/feedback";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

type RouteContext = {
  params: Promise<{ path: string[] }>;
};

type AdminFeedbackMethod = "GET" | "POST" | "PATCH";
const threadsEndpoint = "/internal/admin/feedback/threads";

function privateResponse(body: string, status: number) {
  return new NextResponse(body, {
    status,
    headers: {
      "Cache-Control": "no-store",
      "Referrer-Policy": "no-referrer",
      "X-Robots-Tag": "noindex, nofollow",
    },
  });
}

async function authorize(request: Request) {
  try {
    await verifyCloudflareAccessRequest(request);
    return null;
  } catch (error) {
    if (error instanceof CloudflareAccessConfigurationError) {
      console.error("Cloudflare Access admin configuration is incomplete");
      return privateResponse("Admin access is not configured", 503);
    }
    return privateResponse("Forbidden", 403);
  }
}

function feedbackEndpoint(
  method: AdminFeedbackMethod,
  path: string[],
  requestUrl: URL,
) {
  if (method === "GET" && path.length === 1 && path[0] === "threads") {
    const parsedLimit = Number(requestUrl.searchParams.get("limit") ?? "100");
    const limit = Number.isFinite(parsedLimit)
      ? Math.min(200, Math.max(1, Math.floor(parsedLimit)))
      : 100;
    return `${threadsEndpoint}?limit=${limit}`;
  }

  if (method === "GET" && path.length === 2 && path[0] === "threads" && path[1] === "page") {
    const query = new URLSearchParams();
    for (const field of ["status", "category", "q", "cursor", "limit"]) {
      const value = requestUrl.searchParams.get(field);
      if (value) query.set(field, value);
    }
    return `${threadsEndpoint}/page?${query}`;
  }

  const threadId = path[1];
  if (path[0] !== "threads" || !isFeedbackThreadId(threadId)) return null;

  const thread = `${threadsEndpoint}/${threadId}`;
  if (method === "GET" && path.length === 2) return thread;
  if (path.length === 3) {
    if (method === "POST" && path[2] === "reply") return `${thread}/reply`;
    if (method === "PATCH" && path[2] === "status") return `${thread}/status`;
  }

  return null;
}

async function forward(
  request: Request,
  context: RouteContext,
  method: AdminFeedbackMethod,
) {
  const unauthorized = await authorize(request);
  if (unauthorized) return unauthorized;

  if (method !== "GET") {
    const validationError = validateAdminMutationRequest(request);
    if (validationError) {
      return privateResponse(validationError.body, validationError.status);
    }
  }

  const { path } = await context.params;
  const endpoint = feedbackEndpoint(method, path, new URL(request.url));
  if (!endpoint) return privateResponse("Not found", 404);

  const backendUrl = process.env.BACKEND_URL?.replace(/\/$/, "");
  const adminToken =
    process.env.ADMIN_FEEDBACK_TOKEN?.trim() ||
    process.env.ADMIN_ANALYTICS_TOKEN?.trim();
  if (!backendUrl || !adminToken) {
    return privateResponse("Admin backend is not configured", 503);
  }

  let body: string | undefined;
  if (method !== "GET") {
    body = await request.text();
    if (new TextEncoder().encode(body).byteLength > 16_384) {
      return privateResponse("Request body is too large", 413);
    }
  }

  try {
    const response = await fetch(`${backendUrl}${endpoint}`, {
      method,
      body,
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
        "X-Admin-Token": adminToken,
      },
      cache: "no-store",
      redirect: "manual",
      signal: request.signal,
    });
    const responseBody = await response.text();
    return new NextResponse(responseBody, {
      status: response.status,
      headers: {
        "Cache-Control": "no-store",
        "Referrer-Policy": "no-referrer",
        "Content-Type":
          response.headers.get("Content-Type") ?? "application/json",
        "X-Robots-Tag": "noindex, nofollow",
      },
    });
  } catch {
    return privateResponse("Admin backend is unavailable", 502);
  }
}

export function GET(request: Request, context: RouteContext) {
  return forward(request, context, "GET");
}

export function POST(request: Request, context: RouteContext) {
  return forward(request, context, "POST");
}

export function PATCH(request: Request, context: RouteContext) {
  return forward(request, context, "PATCH");
}
