import type { Metadata } from "next";
import { headers } from "next/headers";

import { getChatGptCopy, resolveChatGptLocale } from "@/lib/chatgpt/copy";
import { localizedPath } from "@/lib/seo";

const canonicalUrl = "https://ottline.app/chatgpt";

async function getPageLocale() {
  const requestHeaders = await headers();
  return resolveChatGptLocale(requestHeaders.get("accept-language"));
}

const card = "rounded-lg border border-border bg-card p-5 sm:p-6";
const link =
  "rounded-sm font-medium underline underline-offset-4 hover:decoration-2 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-brand-navy dark:focus-visible:outline-ring";

export async function generateMetadata(): Promise<Metadata> {
  const { page: copy } = getChatGptCopy(await getPageLocale());
  return {
    title: copy.metaTitle,
    description: copy.metaDescription,
    alternates: { canonical: canonicalUrl },
    openGraph: {
      title: copy.metaTitle,
      description: copy.metaDescription,
      url: canonicalUrl,
    },
  };
}

export default async function ChatGptPage() {
  const locale = await getPageLocale();
  const { page: copy } = getChatGptCopy(locale);

  return (
    <main className="mx-auto max-w-5xl space-y-6 px-4 py-8 sm:px-6 sm:py-12">
      <header className="max-w-2xl space-y-3">
        <p className="text-sm font-bold text-brand-navy dark:text-foreground">
          {copy.metaTitle}
        </p>
        <h1 className="text-3xl font-bold leading-tight tracking-tight sm:text-4xl">
          {copy.heroTitle}
        </h1>
        <p className="leading-relaxed text-muted-foreground">{copy.heroDescription}</p>
      </header>

      <div className="grid items-start gap-4 md:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <section className={card + " space-y-5"}>
          <div className="space-y-1">
            <h2 className="font-semibold">{copy.cards.connectTitle}</h2>
            <p className="text-sm leading-relaxed text-muted-foreground">{copy.cards.connectBody}</p>
          </div>
          <div className="space-y-1">
            <h2 className="font-semibold">{copy.cards.firstRecordTitle}</h2>
            <p className="text-sm leading-relaxed text-muted-foreground">{copy.cards.firstRecordBody}</p>
          </div>
          <div className="space-y-1">
            <h2 className="font-semibold">{copy.reviewTitle}</h2>
            <p className="text-sm leading-relaxed text-muted-foreground">{copy.reviewBody}</p>
          </div>
          <div className="space-y-1 border-t border-border pt-4">
            <h2 className="font-semibold">{copy.cards.disconnectTitle}</h2>
            <p className="text-sm leading-relaxed text-muted-foreground">{copy.cards.disconnectBody}</p>
            <a className={link + " inline-flex min-h-11 items-center text-sm"} href={localizedPath(locale, "/account")}>
              {copy.cards.mySpaceLink}
            </a>
          </div>
        </section>

        <aside className={card + " space-y-3"}>
          <h2 className="font-semibold">{copy.accessTitle}</h2>
          <ul className="space-y-2 text-sm leading-relaxed text-muted-foreground">
            {copy.accessItems.map((item) => <li key={item}>{item}</li>)}
          </ul>
        </aside>
      </div>

      <footer className="flex flex-wrap gap-x-5 text-sm text-muted-foreground">
        <a className={link + " inline-flex min-h-11 items-center"} href={localizedPath(locale, "/privacy")}>
          {copy.privacyLabel}
        </a>
        <a className={link + " inline-flex min-h-11 items-center"} href="mailto:contact@ottline.app">
          {copy.supportLabel}
        </a>
      </footer>
    </main>
  );
}
