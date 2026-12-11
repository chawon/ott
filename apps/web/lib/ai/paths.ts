import { resolveChatGptPublicOrigin } from "@/lib/chatgpt/config";

export const AI_SCOPE = "timeline.read";
export const AI_RESOURCE = "/mcp";
export const AI_ISSUER = "/ai/oauth";
export const AI_RESOURCE_METADATA = "/.well-known/oauth-protected-resource/mcp";
export const AI_AUTH_METADATA = "/.well-known/oauth-authorization-server/ai/oauth";

export function aiOrigin(request: Request | Headers) {
  return new URL(process.env.PUBLIC_AI_ORIGIN ?? resolveChatGptPublicOrigin(request)).origin;
}

export function firstRecordUrl(origin: string, locale: "ko" | "en") {
  const url = new URL(locale === "ko" ? "/ai/first-record" : "/en/ai/first-record", origin);
  url.search = new URLSearchParams({
    utm_source: "mcp_widget",
    utm_medium: "ai_connector",
    utm_campaign: "ai_first_record",
  }).toString();
  return url.href;
}
