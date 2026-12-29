import { NextResponse } from "next/server";
import { readRetentionQuery, readRetentionResponse } from "@/lib/admin-retention.mjs";
import {
  CloudflareAccessConfigurationError,
  verifyCloudflareAccessRequest,
} from "@/lib/cloudflare-access.mjs";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

const privateHeaders = {
  "Cache-Control": "no-store",
  "Referrer-Policy": "no-referrer",
  "X-Robots-Tag": "noindex, nofollow",
};

function privateError(code: string, status: number) {
  return NextResponse.json({ code }, { status, headers: privateHeaders });
}

export async function GET(request: Request) {
  try {
    await verifyCloudflareAccessRequest(request);
  } catch (error) {
    if (error instanceof CloudflareAccessConfigurationError) {
      return privateError("retention_unavailable", 503);
    }
    return privateError("admin_access_required", 403);
  }

  const selection = readRetentionQuery(new URL(request.url).searchParams);
  if (selection.error !== undefined) return privateError(selection.error, 400);

  const backendUrl = process.env.BACKEND_URL?.replace(/\/$/, "");
  const adminToken = process.env.ADMIN_ANALYTICS_TOKEN?.trim();
  if (!backendUrl || !adminToken) return privateError("retention_unavailable", 503);

  const { days, end, scope } = selection;
  const query = new URLSearchParams({ days: String(days), end, scope });

  try {
    const response = await fetch(`${backendUrl}/internal/admin/analytics/retention?${query}`, {
      headers: { "X-Admin-Token": adminToken, Accept: "application/json" },
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.any([request.signal, AbortSignal.timeout(10_000)]),
    });
    if (!response.ok) return privateError("retention_unavailable", 502);

    const data = readRetentionResponse(await response.json(), selection);
    if (!data) return privateError("retention_unavailable", 502);

    return NextResponse.json(data, { headers: privateHeaders });
  } catch {
    return privateError("retention_unavailable", 502);
  }
}
