import { AI_ISSUER, AI_RESOURCE, AI_SCOPE, aiOrigin } from "@/lib/ai/paths";

export function GET(request: Request) {
  const origin = aiOrigin(request);
  return Response.json({
    resource: origin + AI_RESOURCE,
    authorization_servers: [origin + AI_ISSUER],
    scopes_supported: [AI_SCOPE],
    bearer_methods_supported: ["header"],
    resource_documentation: origin + "/ai/connect",
  }, { headers: { "cache-control": "no-store" } });
}
