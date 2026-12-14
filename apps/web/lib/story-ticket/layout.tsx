import type { Metadata, Viewport } from "next";
import Script from "next/script";
import { NextIntlClientProvider } from "next-intl";
import { getMessages, setRequestLocale } from "next-intl/server";
import type { ReactNode } from "react";
import { ThemeProvider } from "@/context/ThemeContext";
import type { TicketLocale } from "./model";

export const metadata: Metadata = {
  robots: { index: false, follow: false },
  referrer: "no-referrer",
};
export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
  viewportFit: "cover",
  colorScheme: "light dark",
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#F8F6F2" },
    { media: "(prefers-color-scheme: dark)", color: "#15120F" },
  ],
};

const theme = `try {
  const root = document.documentElement;
  const mode = localStorage.getItem("theme-mode");
  const dark = mode === "dark" || (mode !== "light" && matchMedia("(prefers-color-scheme: dark)").matches);
  root.classList.toggle("dark", dark);
  root.dataset.theme = dark ? "dark" : "light";
  root.style.colorScheme = root.dataset.theme;
  root.style.backgroundColor = dark ? "#15120F" : "#F8F6F2";
} catch {}`;

export default async function TicketLayout({
  children,
  locale,
}: {
  children: ReactNode;
  locale: TicketLocale;
}) {
  setRequestLocale(locale);
  const {
    Bookshelf,
    Common,
    PwaInstall,
    QuickLogCard,
    ShareBottomSheet,
    Status,
    TitleSearchBox,
    YearEndRecap,
  } = await getMessages({ locale });
  const messages = {
    Bookshelf,
    Common,
    PwaInstall,
    QuickLogCard,
    ShareBottomSheet,
    Status,
    TitleSearchBox,
    YearEndRecap,
  };
  return (
    <html lang={locale} suppressHydrationWarning>
      <body>
        <Script id="story-ticket-theme" strategy="beforeInteractive">
          {theme}
        </Script>
        {/* Ticket addresses are bearer links. This layout loads no analytics or advertising scripts. */}
        <NextIntlClientProvider
          locale={locale}
          messages={messages}
          timeZone="Asia/Seoul"
        >
          <ThemeProvider>{children}</ThemeProvider>
        </NextIntlClientProvider>
      </body>
    </html>
  );
}
