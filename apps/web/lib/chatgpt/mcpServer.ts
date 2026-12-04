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
  timelineStatus,
  timelineTitleType,
} from "@/lib/chatgpt/backend";
import {
  CHATGPT_SCOPES,
  resolveChatGptPublicOrigin,
} from "@/lib/chatgpt/config";
import {
  chatGptWidgetI18n,
  getChatGptCopy,
  resolveChatGptLocale,
} from "@/lib/chatgpt/copy";
import { verifyAccessToken } from "@/lib/chatgpt/tokens";
import { loadWidgetHtml } from "@/lib/chatgpt/widgetHtml";
import { publicCatalogCoverOrigins } from "@/lib/publicCatalogCover";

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
  copy: ReturnType<typeof getChatGptCopy>,
) {
  const labels = copy.widget.enums;
  return recentLogs.map(({ title, status, rating, ott, watchedAt }) => {
    const name = title.year ? `${title.name} (${title.year})` : title.name;
    const isBook = title.type === "book";
    const fields = [
      name,
      labels.type[title.type],
      (isBook ? labels.bookStatus : labels.status)[status],
      watchedAt,
      rating && (isBook ? labels.bookRating : labels.rating)[rating],
      ott,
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
    async ({ limit, type, sort, status, ott }, context) => {
      const toolCopy = copy.tools;
      const auth = context.http?.authInfo;
      if (!auth || !CHATGPT_SCOPES.every((scope) => auth.scopes.includes(scope))) {
        return createUnauthorizedResult(
          publicOrigin,
          toolCopy.authRequired,
          auth ? "insufficient_scope" : "invalid_token",
        );
      }
      let recentLogs: Awaited<ReturnType<typeof listLogs>>;
      try {
        recentLogs = await listLogs({
          token: auth.token,
          limit,
          titleType: type,
          sort,
          status,
          ott,
        });
      } catch (error) {
        if (
          error instanceof TimelineRequestError &&
          (error.status === 401 || error.status === 403)
        ) {
          return createUnauthorizedResult(
            publicOrigin,
            toolCopy.authRequired,
            error.status === 401 ? "invalid_token" : "insufficient_scope",
          );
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
          : toolCopy.recentLogsEmpty;

      return {
        content: [
          {
            type: "text",
            text: [heading, ...formatRecentLogs(recentLogs, copy)].join("\n"),
          },
        ],
        structuredContent: {
          mode: "oauth",
          recentLogs,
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
