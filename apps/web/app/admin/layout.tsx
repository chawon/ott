import type { Metadata, Viewport } from "next";
import { NextIntlClientProvider } from "next-intl";
import { Suspense } from "react";
import { z } from "zod";
import AdminNavigation from "@/components/admin/AdminNavigation";
import { readAdminJson } from "@/lib/admin-read";
import messages from "@/messages/ko.json";
import "../globals.css";

export const dynamic = "force-dynamic";

export const metadata: Metadata = {
  title: "ottline 관리자",
  robots: {
    index: false,
    follow: false,
    googleBot: { index: false, follow: false },
  },
};

export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
  themeColor: "#F8F6F2",
  colorScheme: "light",
};

const inboxCounts = z.object({ counts: z.object({ open: z.number().int().nonnegative() }) });

async function FeedbackBadge() {
  const response = await readAdminJson("/internal/admin/feedback/threads/page?status=OPEN&limit=1");
  const open = inboxCounts.safeParse(response).data?.counts.open;
  if (open === undefined) return null;

  return (
    <span className="rounded-lg bg-secondary px-1.5 py-0.5 text-xs font-semibold text-foreground">
      <span aria-hidden="true">{open > 99 ? "99+" : open}</span>
      <span className="sr-only">미답변 {open}건</span>
    </span>
  );
}

export default function AdminLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="ko">
      <body className="min-h-screen bg-background font-sans text-foreground antialiased">
        <NextIntlClientProvider locale="ko" messages={messages}>
          <header className="border-b border-border bg-card">
            <div className="mx-auto grid max-w-6xl gap-1 px-4 py-2 md:flex md:items-center md:justify-between md:gap-4">
              <a href="/admin" className="inline-flex min-h-12 w-fit items-center font-semibold text-brand-navy">
                ottline 관리
              </a>
              <AdminNavigation feedbackBadge={<Suspense fallback={null}><FeedbackBadge /></Suspense>} />
            </div>
          </header>
          <main className="mx-auto max-w-6xl px-4 py-8">{children}</main>
        </NextIntlClientProvider>
      </body>
    </html>
  );
}
