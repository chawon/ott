import {
  RESOURCE_MIME_TYPE,
  registerAppResource,
  registerAppTool,
} from "@modelcontextprotocol/ext-apps/server";
import {
  type AuthInfo,
  McpServer,
  WebStandardStreamableHTTPServerTransport,
} from "@modelcontextprotocol/server";
import { z } from "zod";

import {
  listLogs,
  TimelineRequestError,
  timelineOccasion,
  timelinePlace,
  timelineStatus,
  timelineTitleType,
} from "@/lib/chatgpt/backend";
import {
  CHATGPT_SCOPES,
  resolveChatGptPublicOrigin,
} from "@/lib/chatgpt/config";
import {
  chatGptWidgetI18n,
  type ChatGptLocale,
  getChatGptCopy,
  resolveChatGptLocale,
} from "@/lib/chatgpt/copy";
import { verifyAccessToken } from "@/lib/chatgpt/tokens";
import { loadWidgetHtml } from "@/lib/chatgpt/widgetHtml";
import { publicCatalogCoverOrigins } from "@/lib/publicCatalogCover";
import en from "@/messages/en.json";
import ko from "@/messages/ko.json";

const contextLabels = {
  en: { place: en.Common.placeLabels, occasion: en.Common.occasionLabels },
  ko: { place: ko.Common.placeLabels, occasion: ko.Common.occasionLabels },
};

const widgetUri = "ui://ottline/chatgpt.html";

const toolNames = {
  listRecentLogs: "timeline.list_recent_logs",
} as const;

const timelineReadSecurityScheme = [
  { type: "oauth2", scopes: [...CHATGPT_SCOPES] },
] as const;

function createUnauthorizedResult(
  publicOrigin: string,
  message: string,
  error: "invalid_token" | "insufficient_scope",
) {
  const metadataUrl = `${publicOrigin}/.well-known/oauth-protected-resource/chatgpt/mcp`;
  return {
    content: [
      {
        type: "text" as const,
        text: message,
      },
    ],
    structuredContent: {
      authRequired: true,
      scopes: CHATGPT_SCOPES,
      mode: "signed_out",
    },
    _meta: {
      "mcp/www_authenticate": [
        `Bearer resource_metadata="${metadataUrl}", scope="${CHATGPT_SCOPES.join(" ")}", error="${error}", error_description="Connect ottline to continue"`,
      ],
    },
    isError: true,
  };
}

function formatRecentLogs(
  recentLogs: Awaited<ReturnType<typeof listLogs>>,
  locale: ChatGptLocale,
) {
  const { widget: { enums: labels, record } } = getChatGptCopy(locale);
  const { place: places, occasion: occasions } = contextLabels[locale];
  return recentLogs.map((log) => {
    const { title, status, rating, ott, watchedAt, seasonNumber, episodeNumber, place, occasion, note } = log;
    const name = title.year ? `${title.name} (${title.year})` : title.name;
    const isBook = title.type === "book";
    const fields = [
      name,
      labels.type[title.type],
      title.type === "series" && seasonNumber !== undefined
        ? record.season.replace("{number}", String(seasonNumber)) : null,
      title.type === "series" && episodeNumber !== undefined
        ? record.episode.replace("{number}", String(episodeNumber)) : null,
      (isBook ? labels.bookStatus : labels.status)[status],
      watchedAt,
      rating && (isBook ? labels.bookRating : labels.rating)[rating],
      ott,
      place && `${record.place} ${places[place]}`,
      occasion && `${record.occasion} ${occasions[occasion]}`,
      note?.trim() && `${record.note} ${note.trim()}`,
    ];
    return fields.filter(Boolean).join(" · ").replace(/\s+/g, " ").trim();
  });
}

function createServer(
  publicOrigin: string,
  locale: ReturnType<typeof resolveChatGptLocale>,
) {
  const server = new McpServer({
    name: "ottline-chatgpt",
    version: "0.1.0",
  });
  const copy = getChatGptCopy(locale);

  registerAppResource(
    server,
    "ottline-chatgpt-widget",
    widgetUri,
    {
      description: copy.server.resourceDescription,
    },
    async () => ({
      contents: [
        {
          uri: widgetUri,
          mimeType: RESOURCE_MIME_TYPE,
          text: loadWidgetHtml({
            defaultLocale: locale,
            i18n: chatGptWidgetI18n,
            contextLabels,
            tools: toolNames,
          }, publicOrigin),
          _meta: {
            ui: {
              csp: {
                resourceDomains: [new URL(publicOrigin).origin, ...publicCatalogCoverOrigins],
              },
            },
          },
        },
      ],
    }),
  );

  registerAppTool(
    server,
    toolNames.listRecentLogs,
    {
      title: copy.server.recentLogsTitle,
      description: copy.server.recentLogsDescription,
      inputSchema: z.strictObject({
        limit: z.number().int().min(1).max(50).default(20),
        type: timelineTitleType.optional(),
        sort: z.enum(["history"]).optional(),
        status: timelineStatus.optional(),
        ott: z.string().optional(),
        place: timelinePlace.optional().describe(copy.server.placeFilter),
        occasion: timelineOccasion.optional().describe(copy.server.occasionFilter),
      }),
      annotations: {
        readOnlyHint: true,
        destructiveHint: false,
        openWorldHint: false,
      },
      _meta: {
        securitySchemes: [...timelineReadSecurityScheme],
        ui: { resourceUri: widgetUri },
      },
    },
    async ({ limit, type, sort, status, ott, place, occasion }, context) => {
      const toolCopy = copy.tools;
      const auth = context.http?.authInfo;
      if (!auth || !CHATGPT_SCOPES.every((scope) => auth.scopes.includes(scope))) {
        return createUnauthorizedResult(
          publicOrigin,
          toolCopy.authRequired,
          auth ? "insufficient_scope" : "invalid_token",
        );
      }
      const canReadContext = auth.extra?.canReadContext === true;
      const contextFiltered = Boolean(place || occasion);
      let recentLogs: Awaited<ReturnType<typeof listLogs>>;
      try {
        recentLogs = await listLogs({
          token: auth.token,
          limit,
          titleType: type,
          sort,
          status,
          ott,
          canReadContext,
          place,
          occasion,
        });
      } catch (error) {
        if (error instanceof TimelineRequestError) {
          if (error.contextConsentRequired) {
            return {
              content: [{ type: "text", text: toolCopy.contextConsentRequired }],
              structuredContent: { mode: "oauth", recentLogs: [], contextConsentRequired: true },
              isError: true,
            };
          }
          if (error.status === 401 || error.status === 403) {
            return createUnauthorizedResult(
              publicOrigin,
              toolCopy.authRequired,
              error.status === 401 ? "invalid_token" : "insufficient_scope",
            );
          }
        }
        console.error("Failed to load recent logs for ottline ChatGPT");
        return {
          content: [
            {
              type: "text",
              text: toolCopy.recentLogsUnavailable,
            },
          ],
          structuredContent: {
            mode: "oauth",
            recentLogs: [],
          },
          isError: true,
        };
      }
      const heading =
        recentLogs.length > 0
          ? toolCopy.recentLogsLoaded
          : contextFiltered ? copy.widget.timeline.noMatches : toolCopy.recentLogsEmpty;

      return {
        content: [
          {
            type: "text",
            text: [heading, ...formatRecentLogs(recentLogs, locale)].join("\n"),
          },
        ],
        structuredContent: {
          mode: "oauth",
          recentLogs,
          ...(canReadContext ? { contextIncluded: true } : {}),
          ...(contextFiltered ? { contextFiltered: true } : {}),
        },
      };
    },
  );

  return server;
}

function buildAuthInfo(request: Request): AuthInfo | undefined {
  const authorization = request.headers.get("authorization");
  if (!authorization || !/^Bearer /i.test(authorization)) {
    return undefined;
  }
  const token = authorization.slice("Bearer ".length).trim();
  const payload = verifyAccessToken(token);
  if (!payload) {
    return undefined;
  }
  return {
    token,
    clientId: payload.cid,
    scopes: payload.scp,
    expiresAt: payload.exp,
    resource: new URL(payload.aud),
    extra: { canReadContext: payload.ctx === true },
  };
}

async function getJsonRpcMethod(request: Request) {
  if (request.method !== "POST") {
    return null;
  }

  try {
    const payload = await request.clone().json();
    if (payload && typeof payload === "object" && "method" in payload) {
      const method = (payload as { method?: unknown }).method;
      return typeof method === "string" ? method : null;
    }
  } catch {
    return null;
  }

  return null;
}

async function patchToolsListResponse(response: Response) {
  try {
    const payload = await response.clone().json();
    if (!payload || typeof payload !== "object") {
      return response;
    }

    const result = (payload as { result?: { tools?: unknown[] } }).result;
    if (!result?.tools || !Array.isArray(result.tools)) {
      return response;
    }

    const tools = result.tools.map((tool) => {
      if (!tool || typeof tool !== "object") {
        return tool;
      }

      const meta = (tool as { _meta?: { securitySchemes?: unknown } })._meta;
      if (!meta?.securitySchemes) {
        return tool;
      }

      return {
        ...tool,
        securitySchemes: meta.securitySchemes,
      };
    });

    const patched = {
      ...payload,
      result: {
        ...result,
        tools,
      },
    };

    const headers = new Headers(response.headers);
    headers.set("content-type", "application/json");
    return new Response(JSON.stringify(patched), {
      status: response.status,
      statusText: response.statusText,
      headers,
    });
  } catch {
    return response;
  }
}

export async function handleMcpRequest(request: Request) {
  const jsonRpcMethod = await getJsonRpcMethod(request);
  const server = createServer(
    resolveChatGptPublicOrigin(request),
    resolveChatGptLocale(request.headers.get("accept-language")),
  );
  const transport = new WebStandardStreamableHTTPServerTransport({
    sessionIdGenerator: undefined,
    enableJsonResponse: true,
  });

  try {
    await server.connect(transport);
    const response = await transport.handleRequest(request, {
      authInfo: buildAuthInfo(request),
    });
    response.headers.set("cache-control", "no-store");
    if (jsonRpcMethod === "tools/list") {
      return patchToolsListResponse(response);
    }
    return response;
  } finally {
    await transport.close();
    await server.close();
  }
}
