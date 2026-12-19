import {
  type AuthorizationRequest,
  type BrowserIdentity,
  browserSession,
  preparedApproval,
} from "./approvalContract";
import {
  currentBrowserIdentity,
  installAiBrowserSession,
  localOnboardingSnapshot,
  onboardingKey,
  rememberAiBrowser,
} from "./browserOnboarding";

export type BrowserApprovalOption =
  | { mode: "checking" | "unavailable" | "empty" }
  | { mode: "local_sync"; count: number }
  | { mode: "browser"; count: number; identity: BrowserIdentity };

export type BrowserApprovalMethod = "browser" | "empty" | "local_sync";
type ApprovalBridge = (
  input: object,
  idempotencyKey?: string,
) => Promise<Response>;

export function createApprovalBridge(
  path: string,
  authorization: AuthorizationRequest,
): ApprovalBridge {
  return (input, key) =>
    fetch(path, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(key ? { "Idempotency-Key": key } : {}),
      },
      body: JSON.stringify({ ...input, authorization }),
      cache: "no-store",
    });
}

function requireBrowser(expected: BrowserIdentity | undefined) {
  const identity = currentBrowserIdentity();
  if (
    !identity ||
    identity.userId !== expected?.userId ||
    identity.deviceId !== expected.deviceId
  ) {
    throw new Error("browser_changed");
  }
  return identity;
}

export async function checkBrowserApproval(
  bridge: ApprovalBridge,
): Promise<BrowserApprovalOption> {
  const identity = currentBrowserIdentity();
  if (identity) {
    const response = await bridge({ operation: "prepare", identity });
    const result = preparedApproval.safeParse(await response.json());
    if (
      !response.ok ||
      !result.success ||
      result.data.browser.status !== "active"
    ) {
      return { mode: "unavailable" };
    }
    requireBrowser(identity);
    return {
      mode: "browser",
      count: result.data.browser.recordCount,
      identity,
    };
  }
  const snapshot = await localOnboardingSnapshot();
  return snapshot.logs.length
    ? {
        mode: "local_sync",
        count: snapshot.logs.filter((log) => !log.deletedAt).length,
      }
    : { mode: "empty" };
}

export async function approveBrowser({
  method,
  option,
  authorization,
  bridge,
  includeContext,
  connected,
}: {
  method: BrowserApprovalMethod;
  option: BrowserApprovalOption;
  authorization: AuthorizationRequest;
  bridge: ApprovalBridge;
  includeContext: boolean;
  connected: (option: BrowserApprovalOption) => void;
}) {
  async function decide() {
    let expected = option.mode === "browser" ? option.identity : undefined;
    if (method === "empty" || method === "local_sync") {
      const snapshot = await localOnboardingSnapshot();
      if ((method === "empty") !== (snapshot.logs.length === 0)) {
        throw new Error("snapshot_changed");
      }
      const onboarding =
        method === "local_sync" ? { mode: method, snapshot } : { mode: method };
      const key = await onboardingKey(authorization, onboarding);
      const response = await bridge(
        { operation: "onboarding", onboarding },
        key,
      );
      if (!response.ok) return response;
      const session = browserSession.parse(await response.json());
      installAiBrowserSession(session);
      expected = { userId: session.userId, deviceId: session.deviceId };
      connected({
        mode: "browser",
        count: snapshot.logs.filter((log) => !log.deletedAt).length,
        identity: expected,
      });
    }
    const identity = requireBrowser(expected);
    const response = await bridge({
      operation: "decision",
      decision: { method: "browser", includeContext, identity },
    });
    if (response.ok) rememberAiBrowser(requireBrowser(identity));
    return response;
  }

  return method !== "browser" && navigator.locks
    ? navigator.locks.request("ottline-ai-onboarding", decide)
    : decide();
}

export function approvalConflict(error: unknown) {
  return (
    error instanceof Error &&
    ["browser_changed", "snapshot_changed"].includes(error.message)
  );
}
