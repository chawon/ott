import { NextRequest, NextResponse } from "next/server";
import createMiddleware from "next-intl/middleware";

import { routing } from "./i18n/routing";
import { AI_APPROVAL_LOCALE_HEADER } from "./lib/ai/approvalLocale";
import { resolveChatGptLocale } from "./lib/chatgpt/copy";
import { isFeedbackPage, isFeedbackWorkerNavigation } from "./lib/feedback";
import { storyTicketLocale } from "./lib/story-ticket/path.mjs";
import {
  CloudflareAccessConfigurationError,
  isAdminPath,
  legacyAdminTarget,
  verifyCloudflareAccessRequest,
} from "./lib/cloudflare-access.mjs";

const handleI18n = createMiddleware(routing);

function protectLocaleCookie(request: NextRequest, response: NextResponse) {
  const destination = request.headers.get("sec-fetch-dest");
  // HTTP LAN browsers omit Fetch Metadata. Next.js also strips router headers,
  // so use the document Accept header when that metadata isn't available.
  const isDocument =
    destination === "document" ||
    (destination === null &&
      request.headers.get("accept")?.includes("text/html"));
  if (isDocument || !response.cookies.has("NEXT_LOCALE")) return response;

  const otherCookies = response.cookies
    .getAll()
    .filter((cookie) => cookie.name !== "NEXT_LOCALE");
  const headers = new Headers(response.headers);
  headers.delete("set-cookie");
  headers.delete("x-middleware-set-cookie");
  const protectedResponse = new NextResponse(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
  for (const cookie of otherCookies) protectedResponse.cookies.set(cookie);
  return protectedResponse;
}

function withPrivateHeaders(response: NextResponse) {
  response.headers.set("Cache-Control", "no-store");
  response.headers.set("Referrer-Policy", "no-referrer");
  response.headers.set("X-Frame-Options", "DENY");
  response.headers.set("X-Robots-Tag", "noindex, nofollow");
  return response;
}

export default async function proxy(request: NextRequest) {
  const { pathname } = request.nextUrl;
  const legacyTarget = legacyAdminTarget(pathname);
  if (legacyTarget) {
    const redirectUrl = request.nextUrl.clone();
    redirectUrl.pathname = legacyTarget;
    redirectUrl.searchParams.delete("token");
    redirectUrl.hash = "";
    return withPrivateHeaders(NextResponse.redirect(redirectUrl, 308));
  }

  if (isAdminPath(pathname)) {
    if (request.nextUrl.searchParams.has("token")) {
      const cleanUrl = request.nextUrl.clone();
      cleanUrl.searchParams.delete("token");
      cleanUrl.hash = "";
      return withPrivateHeaders(NextResponse.redirect(cleanUrl, 308));
    }

    try {
      await verifyCloudflareAccessRequest(request);
      return withPrivateHeaders(NextResponse.next());
    } catch (error) {
      if (error instanceof CloudflareAccessConfigurationError) {
        console.error("Cloudflare Access admin configuration is incomplete");
        return withPrivateHeaders(
          new NextResponse("Admin access is not configured", { status: 503 }),
        );
      }
      return withPrivateHeaders(
        new NextResponse("Forbidden", { status: 403 }),
      );
    }
  }

  if (isFeedbackPage(pathname) &&
      (request.nextUrl.searchParams.has("subject") || request.nextUrl.searchParams.has("body"))) {
    const cleanUrl = request.nextUrl.clone();
    cleanUrl.searchParams.delete("subject");
    cleanUrl.searchParams.delete("body");
    return withPrivateHeaders(NextResponse.redirect(cleanUrl, 307));
  }

  if (pathname === "/chatgpt" || pathname.startsWith("/chatgpt/")) {
    return NextResponse.next();
  }
  if (pathname === "/ai/oauth/authorize") {
    // The root layout cannot read search params. Pass the resolved locale to both renderers.
    const requested = request.nextUrl.searchParams.getAll("ui_locales");
    const locale = resolveChatGptLocale(
      request.headers.get("accept-language"),
      requested.length === 1 ? requested[0] : undefined,
    );
    const requestHeaders = new Headers(request.headers);
    requestHeaders.set(AI_APPROVAL_LOCALE_HEADER, locale);
    return NextResponse.next({ request: { headers: requestHeaders } });
  }
  if (pathname === "/mcp" || pathname.startsWith("/ai/oauth/")) {
    return NextResponse.next();
  }
  if (storyTicketLocale(pathname)) {
    if (pathname.startsWith("/ko/")) {
      const destination = request.nextUrl.clone();
      destination.pathname = pathname.slice(3);
      destination.search = "";
      return withPrivateHeaders(NextResponse.redirect(destination, 307));
    }
    return withPrivateHeaders(NextResponse.next());
  }
  if (
    pathname === "/og" ||
    pathname.startsWith("/og/") ||
    (request.method === "POST" &&
      /^\/(ko|en)\/og\/share-card\/?$/.test(pathname))
  ) {
    return NextResponse.next();
  }

  if (isFeedbackWorkerNavigation(request)) {
    // The forwarded navigation has an empty destination. Give next-intl the
    // document destination it uses to set the locale cookie on redirects.
    const headers = new Headers(request.headers);
    headers.set("sec-fetch-dest", "document");
    const navigation = new NextRequest(request, { headers });
    return protectLocaleCookie(navigation, handleI18n(navigation));
  }

  return protectLocaleCookie(request, handleI18n(request));
}

export const config = {
  // Match only internationalized pathnames
  matcher: [
    "/",
    "/t/:path*",
    "/(ko|en)/:path*",
    "/((?!api|_next|_vercel|chatgpt|.*\\..*).*)",
  ],
};
