import { headers } from "next/headers";
import type { ReactNode } from "react";

import { aiApprovalLocale } from "@/lib/ai/approvalLocale";

const theme = `try {
  const mode = localStorage.getItem("theme-mode");
  if (mode === "light" || mode === "dark") document.documentElement.dataset.theme = mode;
} catch {}`;

export default async function AiLayout({ children }: { children: ReactNode }) {
  const locale = aiApprovalLocale(await headers());
  return (
    <html lang={locale} suppressHydrationWarning>
      <head>
        <link rel="stylesheet" href="/chatgpt-v2.css" />
        <script dangerouslySetInnerHTML={{ __html: theme }} />
      </head>
      <body>{children}</body>
    </html>
  );
}
