"use client";

import { useLocale } from "next-intl";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useEffect, useState } from "react";

import { currentBrowserIdentity, isAiBrowserSameAccount } from "@/lib/ai/browserOnboarding";

const copy = {
  ko: {
    title: "첫 기록 남기기",
    checking: "AI에 연결한 타임라인을 확인하고 있어요.",
    ready: "작품을 고르고 기록을 남긴 뒤, 사용하던 AI에서 다시 조회해 보세요.",
    action: "작품 골라 기록하기",
    recover: "이 브라우저에서 AI에 연결한 타임라인을 확인할 수 없어요. 원래 기기의 기록 연결 코드나 보관한 복구 카드로 내 공간에서 연결한 뒤 기록해 주세요.",
    account: "내 공간 열기",
  },
  en: {
    title: "Leave your first record",
    checking: "Checking which timeline you connected to your AI.",
    ready: "Choose a title and save it. Then ask the AI you connected to read your timeline again.",
    action: "Choose a title to log",
    recover: "We couldn’t confirm the timeline in this browser. Open My space and reconnect with the record connection code or recovery card from your original device before saving.",
    account: "Open My space",
  },
};

function FirstRecordReturn() {
  const ko = useLocale() === "ko";
  const strings = copy[ko ? "ko" : "en"];
  const router = useRouter();
  const search = useSearchParams();
  const [state, setState] = useState<"checking" | "ready" | "recover">("checking");
  const prefix = ko ? "" : "/en";

  useEffect(() => {
    let active = true;
    async function confirm() {
      const identity = currentBrowserIdentity();
      if (!identity || !isAiBrowserSameAccount()) return false;
      const response = await fetch("/api/auth/devices", {
        headers: { "X-User-Id": identity.userId, "X-Device-Id": identity.deviceId },
        cache: "no-store",
      });
      if (!response.ok) return false;
      const devices: unknown = await response.json();
      return isAiBrowserSameAccount() && Array.isArray(devices) &&
        devices.some((device) => device?.id === identity.deviceId);
    }
    void confirm().catch(() => false).then((valid) => {
      if (active) setState(valid ? "ready" : "recover");
    });
    return () => { active = false; };
  }, []);

  function openRecord() {
    if (!isAiBrowserSameAccount()) {
      setState("recover");
      return;
    }
    const params = new URLSearchParams({ quick: "1", quick_focus: "1" });
    for (const [name, value] of [
      ["utm_source", "mcp_widget"], ["utm_medium", "ai_connector"], ["utm_campaign", "ai_first_record"],
    ]) {
      if (search.get(name) === value) params.set(name, value);
    }
    router.push(`${prefix}/?${params}`);
  }

  return (
    <section className="mx-auto grid max-w-xl gap-5 rounded-lg border border-border bg-card p-6">
      <h1 className="text-2xl font-semibold">{strings.title}</h1>
      <p className="text-muted-foreground" role="status">{strings[state]}</p>
      {state === "ready" && <button type="button" className="min-h-12 w-fit rounded-lg border border-border px-4 font-semibold" onClick={openRecord}>{strings.action}</button>}
      {state === "recover" && <a href={`${prefix}/account`} className="min-h-12 w-fit py-3 font-semibold underline">{strings.account}</a>}
    </section>
  );
}

export default function FirstRecordPage() {
  return <Suspense><FirstRecordReturn /></Suspense>;
}
