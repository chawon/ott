import type { Viewport } from "next";
import { headers } from "next/headers";

import { ThemeProvider } from "@/context/ThemeContext";
import { resolveChatGptLocale } from "@/lib/chatgpt/copy";
import "../globals.css";

export const viewport: Viewport = {
  colorScheme: "light dark",
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#F8F6F2" },
    { media: "(prefers-color-scheme: dark)", color: "#15120F" },
  ],
};

const themeInit = `try {
  const mode = localStorage.getItem("theme-mode") || "system";
  const dark = mode === "dark" || (mode === "system" && matchMedia("(prefers-color-scheme: dark)").matches);
  document.documentElement.classList.toggle("dark", dark);
} catch {}`;

export default async function ChatGptLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  const requestHeaders = await headers();
  const locale = resolveChatGptLocale(requestHeaders.get("accept-language"));

  return (
    <html lang={locale} suppressHydrationWarning>
      <head>
        <script dangerouslySetInnerHTML={{ __html: themeInit }} />
      </head>
      <body className="bg-background font-sans text-foreground antialiased">
        <ThemeProvider>{children}</ThemeProvider>
      </body>
    </html>
  );
}
