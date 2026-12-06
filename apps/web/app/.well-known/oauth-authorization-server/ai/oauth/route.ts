import { CHATGPT_BACKEND_ORIGIN } from "@/lib/chatgpt/config";
import { AI_ISSUER, aiOrigin } from "@/lib/ai/paths";

export async function GET(request: Request) {
  const issuer = aiOrigin(request) + AI_ISSUER;
  const headers = { "cache-control": "no-store" };
  try {
    const upstream = await fetch(new URL("/oauth/ai/.well-known/oauth-authorization-server", CHATGPT_BACKEND_ORIGIN), {
      cache: "no-store", redirect: "error",
    });
    if (upstream.ok) {
      const metadata = await upstream.json();
      if (metadata.issuer === issuer && metadata.authorization_endpoint === issuer + "/authorize" &&
          metadata.token_endpoint === issuer + "/token" && metadata.registration_endpoint === issuer + "/register") {
        return Response.json(metadata, { headers });
      }
    }
  } catch {}
  return Response.json({ error: "unavailable" }, { status: 502, headers });
}
