"use client";

import { useEffect, useRef, useState } from "react";

import {
  type AuthorizationRequest, type BrowserIdentity, browserSession, preparedApproval,
} from "@/lib/ai/approvalContract";
import { approvalCopy } from "@/lib/ai/approvalCopy";
import {
  currentBrowserIdentity, installAiBrowserSession, localOnboardingSnapshot,
  onboardingKey, rememberAiBrowser,
} from "@/lib/ai/browserOnboarding";
import { getDeviceId, getUserId } from "@/lib/localStore";

import styles from "./approval.module.css";

type BrowserOption =
  | { mode: "checking" | "unavailable" | "empty" }
  | { mode: "local_sync"; count: number }
  | { mode: "browser"; count: number; identity: BrowserIdentity };
type Method = "browser" | "code" | "deny" | "empty" | "local_sync";
type ErrorKey = "invalidRequest" | "invalidCode" | "invalidDevice" | "conflict" | "unavailable";

export default function ApprovalForm({ locale, authorization, clientName }: {
  locale: "ko" | "en";
  authorization: AuthorizationRequest;
  clientName: string;
}) {
  const copy = approvalCopy[locale];
  const [option, setOption] = useState<BrowserOption>({ mode: "checking" });
  const [selected, setSelected] = useState(false);
  const [error, setError] = useState<ErrorKey>();
  const [busy, setBusy] = useState(false);
  const inFlight = useRef(false);
  const codeInput = useRef<HTMLInputElement>(null);
  const warning = useRef<HTMLParagraphElement>(null);

  async function bridge(input: object, key?: string) {
    return fetch("/ai/oauth/authorize/bridge", {
      method: "POST",
      headers: { "Content-Type": "application/json", ...(key ? { "Idempotency-Key": key } : {}) },
      body: JSON.stringify({ ...input, authorization }),
      cache: "no-store",
    });
  }

  useEffect(() => {
    document.documentElement.lang = locale;
    let active = true;
    const update = (next: BrowserOption) => { if (active) setOption(next); };
    async function checkBrowser() {
      const identity = currentBrowserIdentity();
      if (identity) {
        const response = await fetch("/ai/oauth/authorize/bridge", {
          method: "POST", headers: { "Content-Type": "application/json" }, cache: "no-store",
          body: JSON.stringify({ operation: "prepare", authorization, identity }),
        });
        const result = preparedApproval.safeParse(await response.json());
        const current = currentBrowserIdentity();
        if (!response.ok || !result.success || result.data.browser.status !== "active" ||
            current?.userId !== identity.userId || current.deviceId !== identity.deviceId) {
          update({ mode: "unavailable" });
          return;
        }
        update({ mode: "browser", count: result.data.browser.recordCount, identity });
        return;
      }
      const snapshot = await localOnboardingSnapshot();
      update(snapshot.logs.length ?
        { mode: "local_sync", count: snapshot.logs.filter((log) => !log.deletedAt).length } :
        { mode: "empty" });
    }
    void checkBrowser().catch(() => update({ mode: "unavailable" }));
    return () => { active = false; };
  }, [authorization, locale]);

  useEffect(() => {
    if (error === "invalidCode") codeInput.current?.focus();
    else if (error) warning.current?.focus();
  }, [error]);

  async function finish(method: Method) {
    if (inFlight.current) return;
    inFlight.current = true;
    setError(undefined);
    setBusy(true);
    const pairingCode = codeInput.current?.value ?? "";
    const includeContext = selected;
    try {
      async function decide() {
        let expected = option.mode === "browser" ? option.identity : undefined;
        if (method === "empty" || method === "local_sync") {
          const snapshot = await localOnboardingSnapshot();
          if ((method === "empty") !== (snapshot.logs.length === 0)) throw new Error("snapshot_changed");
          const onboarding = method === "local_sync" ? { mode: method, snapshot } : { mode: method };
          const key = await onboardingKey(authorization, onboarding);
          const response = await bridge({ operation: "onboarding", onboarding }, key);
          if (!response.ok) return response;
          const session = browserSession.parse(await response.json());
          installAiBrowserSession(session);
          expected = { userId: session.userId, deviceId: session.deviceId };
          setOption({ mode: "browser", count: snapshot.logs.filter((log) => !log.deletedAt).length, identity: expected });
        }

        if (method === "deny") return bridge({ operation: "decision", decision: { method } });
        if (method === "code") return bridge({ operation: "decision", decision: { method, pairingCode, includeContext } });
        const identity = currentBrowserIdentity();
        if (!identity || identity.userId !== expected?.userId || identity.deviceId !== expected.deviceId) {
          throw new Error("browser_changed");
        }
        const response = await bridge({ operation: "decision", decision: { method: "browser", includeContext, identity } });
        if (response.ok) {
          if (getUserId() !== identity.userId || getDeviceId() !== identity.deviceId) throw new Error("browser_changed");
          rememberAiBrowser(identity);
        }
        return response;
      }

      const createsBrowser = method === "empty" || method === "local_sync";
      const response = createsBrowser && navigator.locks ?
        await navigator.locks.request("ottline-ai-onboarding", decide) : await decide();
      const result = await response.json();
      if (response.ok && typeof result.redirect === "string") {
        if (codeInput.current) codeInput.current.value = "";
        window.location.assign(result.redirect);
        return;
      }
      if (result.reason === "invalid_pairing_code") setError("invalidCode");
      else if (response.status === 401) setError("invalidDevice");
      else if (response.status === 409) setError("conflict");
      else setError(response.status === 400 ? "invalidRequest" : "unavailable");
    } catch (failure) {
      const conflict = failure instanceof Error && ["browser_changed", "snapshot_changed"].includes(failure.message);
      setError(conflict ? "conflict" : "unavailable");
    } finally {
      inFlight.current = false;
      setBusy(false);
    }
  }

  return (
    <main className="approval-shell" lang={locale}>
      <header className="approval-header surface">
        <span className="brand-label">ottline</span>
        <h1>{copy.heading(clientName.trim() || copy.untitled)}</h1>
      </header>
      <section className={`approval-scope surface ${styles.scope}`} aria-labelledby="ai-shared-fields">
        <h2 id="ai-shared-fields">{copy.scope}</h2>
        <p>{copy.basic}</p>
        <label className={styles.checkbox}>
          <input type="checkbox" name="include_context" checked={selected} onChange={(event) => setSelected(event.currentTarget.checked)} disabled={busy} />
          {copy.context}
        </label>
        <p>{copy.control}</p>
      </section>
      <section className={`surface ${styles.actions}`}>
        {option.mode === "checking" && <p role="status">{copy.checking}</p>}
        {option.mode === "unavailable" && <p>{copy.invalidDevice}</p>}
        {option.mode === "browser" && <>
          <p>{copy.currentCount(option.count)}</p>
          <button className="button approval-confirm" type="button" disabled={busy} onClick={() => void finish("browser")}>{copy.current}</button>
        </>}
        {option.mode === "local_sync" && <>
          <p>{copy.localCount(option.count)}</p>
          <button className="button approval-confirm" type="button" disabled={busy} onClick={() => void finish("local_sync")}>{copy.current}</button>
        </>}
        {option.mode === "empty" && <>
          <p>{copy.startHelp}</p>
          <button className="button approval-confirm" type="button" disabled={busy} onClick={() => void finish("empty")}>{copy.begin}</button>
        </>}
        <details className="approval-review">
          <summary>{copy.codeOption}</summary>
          <form className="approval-form" onSubmit={(event) => { event.preventDefault(); void finish("code"); }}>
            <label htmlFor="ai-pairing-code">{copy.codeLabel}</label>
            <input id="ai-pairing-code" name="pairing_code" ref={codeInput} type="password" required autoComplete="off"
              autoCapitalize="off" spellCheck={false} aria-invalid={error === "invalidCode" || undefined}
              aria-describedby={error === "invalidCode" ? "ai-code-help ai-approval-error" : "ai-code-help"} />
            <p id="ai-code-help">{copy.codeHelp}</p>
            <button className="button" type="submit" disabled={busy}>{copy.codeAction}</button>
          </form>
        </details>
        <button className="button" type="button" disabled={busy} onClick={() => void finish("deny")}>{copy.deny}</button>
        {busy && <p role="status">{copy.working}</p>}
        {error && <p ref={warning} className={styles.error} id="ai-approval-error" tabIndex={-1} role="alert">{copy[error]}</p>}
      </section>
    </main>
  );
}
