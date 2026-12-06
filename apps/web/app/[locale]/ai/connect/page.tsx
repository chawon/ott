import { headers } from "next/headers";
import { getLocale } from "next-intl/server";

import { AI_RESOURCE, aiOrigin } from "@/lib/ai/paths";

export default async function AiConnectPage() {
  const ko = (await getLocale()) === "ko";
  const endpoint = aiOrigin(await headers()) + AI_RESOURCE;
  return (
    <section className="mx-auto grid max-w-xl gap-5 rounded-lg border border-border bg-card p-6">
      <h1 className="text-2xl font-semibold">{ko ? "AI와 내 타임라인 연결하기" : "Use your timeline with AI"}</h1>
      <p>{ko
        ? "사용 중인 AI에서 원격 연결을 추가할 수 있다면 아래 주소를 입력하고, 어떤 기록을 읽을지 골라 주세요."
        : "If your AI supports remote connections, add the address below and choose what it may read."}</p>
      <code className="select-all rounded-lg border border-border p-3 [overflow-wrap:anywhere]">{endpoint}</code>
      <p className="text-muted-foreground">{ko
        ? "기록은 ottline에서 직접 남길 수 있어요. AI 연결은 내 공간의 기기 목록에서 해제할 수 있어요."
        : "Open ottline to save a record or disconnect the AI in My space."}</p>
    </section>
  );
}
