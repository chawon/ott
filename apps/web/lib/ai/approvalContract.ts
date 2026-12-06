import { z } from "zod";

export const authorizationRequest = z.object({
  client_id: z.string().min(1),
  redirect_uri: z.url(),
  response_type: z.literal("code"),
  code_challenge: z.string().min(1),
  code_challenge_method: z.literal("S256"),
  scope: z.string().optional(),
  resource: z.string().optional(),
  state: z.string().optional(),
});

export const browserIdentity = z.object({ userId: z.uuid(), deviceId: z.uuid() });
export const browserSession = browserIdentity.extend({
  pairingCode: z.string().regex(/^[A-Z0-9]{8}$/),
});
export const preparedApproval = z.object({
  clientName: z.string(),
  scopes: z.array(z.string()),
  browser: z.discriminatedUnion("status", [
    z.object({ status: z.literal("active"), recordCount: z.number().int().nonnegative() }),
    z.object({ status: z.literal("unavailable") }),
  ]),
});

export type AuthorizationRequest = z.infer<typeof authorizationRequest>;
export type BrowserIdentity = z.infer<typeof browserIdentity>;
export type BrowserSession = z.infer<typeof browserSession>;
export type PreparedApproval = z.infer<typeof preparedApproval>;
