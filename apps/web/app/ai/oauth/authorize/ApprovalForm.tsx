"use client";

import { useEffect, useRef, useState } from "react";

import type { AuthorizationRequest } from "@/lib/ai/approvalContract";
import { approvalCopy } from "@/lib/ai/approvalCopy";
import {
  approvalConflict, approveBrowser, type BrowserApprovalMethod, type BrowserApprovalOption,
  checkBrowserApproval, createApprovalBridge,
} from "@/lib/ai/browserApproval";

import styles from "./approval.module.css";

type Method = BrowserApprovalMethod | "code" | "deny";
const bridgePath = "/ai/oauth/authorize/bridge";
type ErrorKey = "invalidRequest" | "invalidCode" | "invalidDevice" | "conflict" | "unavailable";

export default function ApprovalForm({ locale, authorization, clientName }: {
  locale: "ko" | "en";
  authorization: AuthorizationRequest;
  clientName: string;
}) {
  const copy = approvalCopy[locale];
  const [option, setOption] = useState<BrowserApprovalOption>({ mode: "checking" });
  const [selected, setSelected] = useState(false);
  const [error, setError] = useState<ErrorKey>();
  const [busy, setBusy] = useState(false);
  const inFlight = useRef(false);
  const codeInput = useRef<HTMLInputElement>(null);
  const warning = useRef<HTMLParagraphElement>(null);

  useEffect(() => {
    document.documentElement.lang = locale;
    let active = true;
    const update = (next: BrowserApprovalOption) => { if (active) setOption(next); };
    void checkBrowserApproval(createApprovalBridge(bridgePath, authorization))
      .then(update)
      .catch(() => update({ mode: "unavailable" }));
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
      const bridge = createApprovalBridge(bridgePath, authorization);
      const response = method === "deny"
        ? await bridge({ operation: "decision", decision: { method } })
        : method === "code"
          ? await bridge({ operation: "decision", decision: { method, pairingCode, includeContext } })
          : await approveBrowser({ method, option, authorization, bridge, includeContext, connected: setOption });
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
      setError(approvalConflict(failure) ? "conflict" : "unavailable");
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
