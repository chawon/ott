import { RESOURCE_MIME_TYPE, registerAppResource, registerAppTool } from "@modelcontextprotocol/ext-apps/server";
import { McpServer, WebStandardStreamableHTTPServerTransport } from "@modelcontextprotocol/server";

import { resolveChatGptLocale } from "@/lib/chatgpt/copy";
import { loadWidgetHtml } from "@/lib/chatgpt/widgetHtml";
import { publicCatalogCoverOrigins } from "@/lib/publicCatalogCover";

import { aiCopy } from "./copy";
import { AI_RESOURCE_METADATA, AI_SCOPE, aiOrigin, firstRecordUrl } from "./paths";
import { type AiTimelineLog, readAiTimeline, timelineInput } from "./timeline";

const widgetUri = "ui://ottline/ai-timeline.html";
const tool = "timeline.list_recent_logs";

function describeLog(log: AiTimelineLog, copy: typeof aiCopy.en | typeof aiCopy.ko) {
  const book = log.title.type === "book";
  const name = log.title.year ? `${log.title.name} (${log.title.year})` : log.title.name;
  return [
    name, copy.enums.type[log.title.type], (book ? copy.enums.bookStatus : copy.enums.status)[log.status],
    log.watchedAt, log.rating && (book ? copy.enums.bookRating : copy.enums.rating)[log.rating],
    log.ott, log.place && copy.place[log.place], log.occasion && copy.occasion[log.occasion], log.note,
  ].filter(Boolean).join(" · ").replace(/\s+/g, " ").trim();
}

export async function handleAiMcp(request: Request) {
  const origin = aiOrigin(request);
  const metadata = `${origin}${AI_RESOURCE_METADATA}`;
  const token = /^Bearer ([^\s]+)$/i.exec(request.headers.get("authorization") ?? "")?.[1];
  const challenge = (error?: string) =>
    `Bearer resource_metadata="${metadata}", scope="${AI_SCOPE}"${error ? `, error="${error}"` : ""}`;
  if (!token) return new Response(null, {
    status: 401,
    headers: { "www-authenticate": challenge(), "cache-control": "no-store" },
  });
  const locale = resolveChatGptLocale(request.headers.get("accept-language"));
  const copy = aiCopy[locale];
  const server = new McpServer({ name: "ottline", version: "0.1.0" });
  const returnUrls = { ko: firstRecordUrl(origin, "ko"), en: firstRecordUrl(origin, "en") };
  let authError: "invalid_token" | "insufficient_scope" | undefined;

  registerAppResource(server, "ottline-timeline-widget", widgetUri, { description: copy.title }, async () => ({
    contents: [{
      uri: widgetUri,
      mimeType: RESOURCE_MIME_TYPE,
      text: loadWidgetHtml({
        defaultLocale: locale, i18n: aiCopy, tool, returnUrls, coverOrigins: publicCatalogCoverOrigins,
      }, origin, "ai-timeline-widget.html"),
      _meta: { ui: { csp: { resourceDomains: [origin, ...publicCatalogCoverOrigins] } } },
    }],
  }));
  registerAppTool(server, tool, {
    title: copy.tool,
    description: copy.toolDescription,
    inputSchema: timelineInput,
    annotations: { readOnlyHint: true, destructiveHint: false, openWorldHint: false },
    _meta: {
      securitySchemes: [{ type: "oauth2", scopes: [AI_SCOPE] }],
      ui: { resourceUri: widgetUri },
    },
  }, async (input) => {
    const result = await readAiTimeline(token, input).catch(() => ({ state: "unavailable" } as const));
    const { state } = result;
    const recentLogs = "items" in result ? result.items : undefined;
    const returnUrl = state === "empty_timeline" ? returnUrls[locale] : undefined;
    if (state === "invalid_token" || state === "insufficient_scope") authError = state;
    return {
      content: [{
        type: "text" as const,
        text: [
          copy.states[state],
          ...(recentLogs ?? []).map((log) => `- ${describeLog(log, copy)}`),
          returnUrl && `[${copy.firstRecord}](${returnUrl})`,
        ].filter(Boolean).join("\n"),
      }],
      structuredContent: { state, recentLogs, firstRecordUrl: returnUrl },
      ...(authError ? { _meta: { "mcp/www_authenticate": [challenge(authError)] } } : {}),
      ...(recentLogs ? {} : { isError: true }),
    };
  });

  const transport = new WebStandardStreamableHTTPServerTransport({
    sessionIdGenerator: undefined, enableJsonResponse: true,
  });
  try {
    await server.connect(transport);
    const response = await transport.handleRequest(request);
    response.headers.set("cache-control", "no-store");
    if (authError) response.headers.set("www-authenticate", challenge(authError));
    return response;
  } finally {
    await transport.close();
    await server.close();
  }
}
