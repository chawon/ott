import { z } from "zod";

import {
  type ApprovalConnector,
  authorizationParams,
  decideAiApproval,
  prepareAiApproval,
  prepareAiBrowser,
  validatedAiCallback,
} from "@/lib/ai/approvalBackend";
import {
  authorizationRequest,
  browserIdentity,
  browserSession,
  preparedApproval,
} from "@/lib/ai/approvalContract";
import { aiOrigin } from "@/lib/ai/paths";
import { resolveChatGptPublicOrigin } from "@/lib/chatgpt/config";

const onboardingRequest = z.discriminatedUnion("mode", [
  z.strictObject({ mode: z.literal("empty") }),
  z.strictObject({
    mode: z.literal("local_sync"),
    snapshot: z.object({
      titles: z.array(z.record(z.string(), z.unknown())),
      logs: z.array(z.record(z.string(), z.unknown())),
      history: z.array(z.record(z.string(), z.unknown())),
    }),
  }),
]);
const decision = z.discriminatedUnion("method", [
  z.strictObject({ method: z.literal("deny") }),
  z.strictObject({
    method: z.literal("code"),
    pairingCode: z.string(),
    includeContext: z.boolean(),
  }),
  z.strictObject({
    method: z.literal("browser"),
    identity: browserIdentity,
    includeContext: z.boolean(),
  }),
]);
const bridgeRequest = z.discriminatedUnion("operation", [
  z.object({
    operation: z.literal("prepare"),
    authorization: authorizationRequest,
    identity: browserIdentity,
  }),
  z.object({
    operation: z.literal("onboarding"),
    authorization: authorizationRequest,
    onboarding: onboardingRequest,
  }),
  z.object({
    operation: z.literal("decision"),
    authorization: authorizationRequest,
    decision,
  }),
]);
const failure = z.object({
  error: z.enum(["invalid_device", "invalid_request", "onboarding_conflict"]),
  reason: z.enum(["invalid_pairing_code", "invalid_device"]).optional(),
});

function reply(body: object, status = 200) {
  return Response.json(body, {
    status,
    headers: { "cache-control": "no-store" },
  });
}

async function forwardError(upstream: Response) {
  if (![400, 401, 409].includes(upstream.status))
    return reply({ error: "unavailable" }, 502);
  const value = failure.safeParse(await upstream.json().catch(() => null));
  return reply(
    value.success ? value.data : { error: "invalid_request" },
    upstream.status,
  );
}

export async function handleApprovalBridge(
  request: Request,
  connector: ApprovalConnector,
) {
  try {
    const origin =
      connector === "chatgpt"
        ? new URL(resolveChatGptPublicOrigin(request)).origin
        : aiOrigin(request);
    if (
      request.headers.get("origin") !== origin ||
      request.headers.get("content-type")?.split(";")[0] !== "application/json"
    ) {
      return reply({ error: "invalid_request" }, 403);
    }
    const parsed = bridgeRequest.safeParse(
      await request.json().catch(() => null),
    );
    if (!parsed.success) return reply({ error: "invalid_request" }, 400);
    const input = parsed.data;
    const { authorization } = input;
    const agent = request.headers.get("user-agent");

    if (input.operation === "prepare") {
      const upstream = await prepareAiApproval(
        authorization,
        input.identity,
        agent,
        connector,
      );
      if (!upstream.ok) return forwardError(upstream);
      return reply(preparedApproval.parse(await upstream.json()));
    }
    if (input.operation === "onboarding") {
      const key = request.headers.get("idempotency-key");
      if (!key || !/^[A-Za-z0-9_-]{43}$/.test(key))
        return reply({ error: "invalid_request" }, 400);
      const upstream = await prepareAiBrowser(
        authorization,
        input.onboarding,
        key,
        agent,
        connector,
      );
      if (!upstream.ok) return forwardError(upstream);
      return reply(browserSession.parse(await upstream.json()));
    }

    const { method } = input.decision;
    const params = authorizationParams(authorization);
    params.set("decision", method === "deny" ? "deny" : "approve");
    if (method !== "deny") {
      params.set("login_method", method);
      if (input.decision.includeContext) params.set("include_context", "true");
    }
    if (method === "code")
      params.set(
        "pairing_code",
        input.decision.pairingCode.trim().toUpperCase(),
      );
    const upstream = await decideAiApproval(
      params,
      method === "browser" ? input.decision.identity : undefined,
      agent,
      connector,
    );
    if (upstream.status !== 303) return forwardError(upstream);
    const redirect = validatedAiCallback(
      upstream.headers.get("location"),
      authorization,
    );
    return redirect
      ? reply({ redirect })
      : reply({ error: "unavailable" }, 502);
  } catch {
    return reply({ error: "unavailable" }, 502);
  }
}
