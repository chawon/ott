"use client";

import { useEffect, useRef, useState } from "react";
import AdminRetentionTables, { type RetentionReport } from "./AdminRetentionTables";
import { formatKstSnapshotTime } from "@/lib/admin-report.mjs";

type Scope = RetentionReport["scope"];
type ScopeLink = { scope: Scope; href: string };
type RequestState =
  | { status: "loading" | "error" | "access"; query: string }
  | { status: "ready"; query: string; data: RetentionReport };

const scopeLabels: Record<Scope, string> = {
  all: "전체",
  movie: "영화",
  series: "시리즈",
  book: "책",
};

const focusClass = "focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy";

export default function AdminRetentionBoard({
  days,
  end,
  scope,
  scopeLinks,
}: {
  days: number;
  end: string;
  scope: Scope;
  scopeLinks: ScopeLink[];
}) {
  const query = new URLSearchParams({ days: String(days), end, scope }).toString();
  const [state, setState] = useState<RequestState>({ status: "loading", query });
  const [attempt, setAttempt] = useState(0);
  const section = useRef<HTMLElement>(null);
  const current = state.query === query ? state : { status: "loading" as const };

  useEffect(() => {
    const request = new AbortController();

    async function load() {
      try {
        const response = await fetch(`/admin/api/analytics/retention?${query}`, {
          headers: { Accept: "application/json" },
          cache: "no-store",
          redirect: "manual",
          signal: request.signal,
        });
        if (request.signal.aborted) return;

        const isHtml = response.headers.get("content-type")?.includes("text/html");
        if (
          response.type === "opaqueredirect" ||
          response.status === 401 ||
          response.status === 403 ||
          (response.ok && isHtml)
        ) {
          setState({ status: "access", query });
          return;
        }
        if (!response.ok) {
          setState({ status: "error", query });
          return;
        }

        const data: RetentionReport = await response.json();
        if (!request.signal.aborted) setState({ status: "ready", query, data });
      } catch {
        if (!request.signal.aborted) setState({ status: "error", query });
      }
    }

    void load();
    return () => request.abort();
  }, [query, attempt]);

  function retry() {
    section.current?.focus({ preventScroll: true });
    setState({ status: "loading", query });
    setAttempt((previous) => previous + 1);
  }

  return (
    <section
      id="record-retention"
      ref={section}
      tabIndex={-1}
      aria-labelledby="record-retention-heading"
      className="min-w-0 scroll-mt-48 space-y-3"
    >
      <div className="space-y-3 rounded-lg border border-border bg-card p-4 sm:p-5">
        <div className="space-y-1">
          <h2 id="record-retention-heading" className="text-base font-semibold">기록 정착·잔존</h2>
          <p className="text-sm leading-6 text-muted-foreground">보유한 기록과 첫날의 기록 방식, 이후 달에 다시 남긴 기록을 확인해요.</p>
        </div>
        <nav aria-label="기록 정착·잔존 매체" className="grid grid-cols-4 gap-1.5 sm:inline-grid sm:min-w-72">
          {scopeLinks.map((link) => (
            <a
              key={link.scope}
              href={link.href}
              aria-current={link.scope === scope ? "page" : undefined}
              className={`inline-flex min-h-12 items-center justify-center rounded-lg border px-2 text-sm ${focusClass} ${link.scope === scope
                ? "border-brand-navy bg-brand-navy font-semibold text-white"
                : "border-border hover:bg-secondary"}`}
            >
              {scopeLabels[link.scope]}
            </a>
          ))}
        </nav>
        <p className="text-xs leading-5 text-muted-foreground">보유·묶음·월별 집계에 선택한 매체를 적용해요. 완주·완독과 취향 비교는 항상 전체 매체 기준이에요.</p>
        <p className="text-xs text-muted-foreground sm:hidden">화면보다 넓은 표는 좌우로 밀어 볼 수 있어요.</p>
      </div>
      {current.status === "loading" && (
        <p role="status" className="rounded-lg border border-border bg-card p-4 text-sm text-muted-foreground">기록 정착 집계를 불러오는 중이에요.</p>
      )}
      {current.status === "access" && (
        <div className="space-y-2 rounded-lg border border-border bg-card p-4">
          <p role="alert" className="text-sm">관리자 인증을 다시 확인해 주세요.</p>
          <button type="button" onClick={() => window.location.reload()} className={`min-h-12 rounded-lg border border-border px-3 text-sm font-semibold ${focusClass}`}>
            관리자 인증 확인
          </button>
        </div>
      )}
      {current.status === "error" && (
        <div className="space-y-2 rounded-lg border border-border bg-card p-4">
          <p role="alert" className="text-sm">기록 정착 집계를 불러오지 못했어요.</p>
          <button type="button" onClick={retry} className={`min-h-12 rounded-lg border border-border px-3 text-sm font-semibold ${focusClass}`}>
            다시 조회하기
          </button>
        </div>
      )}
      {current.status === "ready" && (
        <>
          <p className="text-xs text-muted-foreground">집계 시각 {formatKstSnapshotTime(current.data.generatedAt)}</p>
          <AdminRetentionTables data={current.data} />
        </>
      )}
    </section>
  );
}
