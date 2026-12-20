"use client";

import { useLocale } from "next-intl";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useEffect, useRef, useState } from "react";

import {
  checkAiFirstRecordBrowser, confirmFirstRecordDevice, pairAiFirstRecord,
} from "@/lib/ai/firstRecordBrowser";
import { firstRecordCopy } from "@/lib/ai/firstRecordCopy";
import { firstRecordTracking, rememberFirstRecordDevice } from "@/lib/ai/firstRecordScope";

const actionClass = "min-h-12 w-fit rounded-lg border border-border px-4 py-2 font-semibold hover:bg-ott-paper-strong focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50";
const linkClass = "inline-flex min-h-12 w-fit items-center rounded-lg py-2 font-semibold underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring";
const panelClass = "grid gap-3 rounded-lg border border-border bg-card p-4";

type Connection = Awaited<ReturnType<typeof checkAiFirstRecordBrowser>> | { state: "checking" };
type PairError = Exclude<Awaited<ReturnType<typeof pairAiFirstRecord>>["state"], "paired_by_code">;

function FirstRecordReturn() {
  const ko = useLocale() === "ko";
  const strings = firstRecordCopy[ko ? "ko" : "en"];
  const router = useRouter();
  const search = useSearchParams();
  const [connection, setConnection] = useState<Connection>({ state: "checking" });
  const [checkVersion, setCheckVersion] = useState(0);
  const [confirmed, setConfirmed] = useState(false);
  const [error, setError] = useState<PairError>();
  const [busy, setBusy] = useState(false);
  const pairRequest = useRef<AbortController | null>(null);
  const codeInput = useRef<HTMLInputElement>(null);
  const errorMessage = useRef<HTMLParagraphElement>(null);
  const prefix = ko ? "" : "/en";
  const account = `${prefix}/account?ai_reconnect=1`;
  const guide = `${prefix}/ai/connect?ai_reconnect=1`;
  const canRecover = connection.state === "other_browser_empty" ||
    (connection.state === "device_revoked" && connection.canRecover);
  const canWrite = connection.state === "ready" || connection.state === "paired_by_code";

  useEffect(() => {
    let active = true;
    void checkAiFirstRecordBrowser().then((checked) => {
      if (active) setConnection(checked);
    });
    return () => { active = false; };
  }, [checkVersion]);

  useEffect(() => () => { pairRequest.current?.abort(); }, []);

  useEffect(() => {
    if (error === "invalid") codeInput.current?.focus();
    else if (error) errorMessage.current?.focus();
  }, [error]);

  function retry() {
    setError(undefined);
    setConfirmed(false);
    setConnection({ state: "checking" });
    setCheckVersion((value) => value + 1);
  }

  async function pair() {
    if (!confirmed || !canRecover || pairRequest.current) return;
    const controller = new AbortController();
    pairRequest.current = controller;
    setError(undefined);
    setBusy(true);
    try {
      const result = await pairAiFirstRecord(codeInput.current?.value ?? "", () => !controller.signal.aborted);
      if (controller.signal.aborted) return;
      if (result.state === "paired_by_code") {
        if (codeInput.current) codeInput.current.value = "";
        setConfirmed(false);
        setConnection(result);
      } else {
        setError(result.state);
      }
    } catch {
      if (!controller.signal.aborted) setError("unavailable");
    } finally {
      pairRequest.current = null;
      if (!controller.signal.aborted) setBusy(false);
    }
  }

  async function openRecord() {
    if (!canWrite || busy) return;
    setBusy(true);
    try {
      if (await confirmFirstRecordDevice(connection.identity)) {
        rememberFirstRecordDevice(connection.identity);
        const params = firstRecordTracking(search);
        params.set("quick", "1");
        params.set("quick_focus", "1");
        params.set("ai_reconnect", "1");
        router.push(`${prefix}/?${params}`);
        return;
      }
      retry();
    } catch {
      setConnection({ state: "check_failed" });
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="mx-auto grid max-w-xl gap-5 rounded-lg border border-border bg-ott-paper p-4 sm:p-6">
      <h1 className="text-2xl font-semibold">{strings.title}</h1>
      <p className="text-muted-foreground" role="status">
        {connection.state === "device_revoked" && !connection.canRecover
          ? strings.revokedPending
          : strings[connection.state]}
      </p>
      {canWrite && <button type="button" className={actionClass} disabled={busy} onClick={() => void openRecord()}>{strings.action}</button>}
      {connection.state === "ready" && <a href={account} className={linkClass}>{strings.accountCode}</a>}
      {(connection.state === "paired_by_code" || connection.state === "other_browser_has_records") &&
        <a href={guide} className={linkClass}>{strings.guide}</a>}
      {connection.state === "check_failed" &&
        <button type="button" className={actionClass} onClick={retry}>{strings.retry}</button>}
      {connection.state === "check_failed" || connection.state === "other_browser_has_records" ||
        (connection.state === "device_revoked" && !connection.canRecover)
        ? <a href={account} className={linkClass}>{connection.state === "other_browser_has_records" ? strings.accountCode : strings.account}</a>
        : null}
      {canRecover && <>
        <section className={panelClass} aria-labelledby="source-approval">
          <h2 className="text-lg font-semibold" id="source-approval">{strings.linkHeading}</h2>
          <p className="text-muted-foreground">{strings.linkHelp}</p>
          <label className="flex min-h-12 items-center gap-2 font-semibold">
            <input type="checkbox" checked={confirmed} disabled={busy} onChange={(event) => {
              setConfirmed(event.currentTarget.checked);
              setError(undefined);
            }} />
            {strings.confirmSource}
          </label>
          {confirmed && (
            <form className="grid gap-3" onSubmit={(event) => { event.preventDefault(); void pair(); }}>
              <label htmlFor="first-record-pairing-code" className="font-semibold">{strings.pairingCode}</label>
              <input id="first-record-pairing-code" ref={codeInput} type="password" data-clarity-mask="true"
                className="min-h-12 w-full rounded-lg border border-border bg-background px-3 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                aria-invalid={error === "invalid" || undefined} aria-describedby={error ? "first-record-pairing-error" : undefined}
                autoComplete="off" autoCapitalize="characters" spellCheck={false} required disabled={busy} />
              <div className="flex flex-wrap gap-2">
                <button className={actionClass} type="submit" disabled={busy}>{strings.pair}</button>
                <button className={actionClass} type="button" onClick={() => {
                  pairRequest.current?.abort();
                  setConfirmed(false);
                  setError(undefined);
                  setBusy(false);
                }}>{strings.cancel}</button>
              </div>
              {busy && <p role="status">{strings.pairing}</p>}
              {error && <p ref={errorMessage} className="text-foreground" id="first-record-pairing-error" role="alert" tabIndex={-1}>{strings[error]}</p>}
              {error === "changed" && <button type="button" className={actionClass} onClick={retry}>{strings.retry}</button>}
            </form>
          )}
        </section>
        <section className={panelClass} aria-labelledby="reconnect-approval">
          <h2 className="text-lg font-semibold" id="reconnect-approval">{strings.reconnectHeading}</h2>
          <p className="text-muted-foreground">{strings.reconnect}</p>
          <p className="text-muted-foreground">{strings.reconnectOtherWindow}</p>
          <a href={guide} className={linkClass}>{strings.guide}</a>
        </section>
      </>}
    </section>
  );
}

export default function FirstRecordPage() {
  return <Suspense><FirstRecordReturn /></Suspense>;
}
