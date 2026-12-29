"use client";

import { usePathname } from "next/navigation";
import type { ReactNode } from "react";

const items = [
  { href: "/admin", label: "개요" },
  { href: "/admin/analytics", label: "기능·유입 분석" },
  { href: "/admin/feedback", label: "문의함" },
];
const menuControl = "flex min-h-12 min-w-0 items-center justify-center gap-1 rounded-lg border px-2 text-center text-sm sm:px-3";

export default function AdminNavigation({ feedbackBadge }: { feedbackBadge: ReactNode }) {
  const pathname = usePathname();

  return (
    <nav aria-label="관리자 메뉴" className="grid grid-cols-[auto_minmax(0,1fr)_auto_auto] gap-1 md:flex md:gap-2">
      {items.map(({ href, label }) => {
        const current = pathname === href;
        return (
          <a href={href} key={href} aria-current={current ? "page" : undefined}
            className={`${menuControl} ${current
              ? "border-brand-navy bg-brand-navy font-semibold text-white"
              : "border-transparent text-muted-foreground hover:bg-secondary hover:text-foreground"}`}>
            <span>{label}</span>{href === "/admin/feedback" && feedbackBadge}
          </a>
        );
      })}
      <a href="/admin/logout" className={`${menuControl} border-transparent text-muted-foreground hover:bg-secondary hover:text-foreground`}>
        로그아웃
      </a>
    </nav>
  );
}
