import type { ReactNode } from "react";

const theme = `try {
  const mode = localStorage.getItem("theme-mode");
  if (mode === "light" || mode === "dark") document.documentElement.dataset.theme = mode;
} catch {}`;

export default function AiLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="ko" suppressHydrationWarning>
      <head>
        <link rel="stylesheet" href="/chatgpt-v2.css" />
        <script dangerouslySetInnerHTML={{ __html: theme }} />
      </head>
      <body>{children}</body>
    </html>
  );
}
