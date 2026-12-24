import { ExternalLink } from "lucide-react";
import type { Metadata } from "next";
import { headers } from "next/headers";
import { getTranslations } from "next-intl/server";
import { Link } from "@/i18n/routing";
import { AI_RESOURCE, aiOrigin } from "@/lib/ai/paths";
import {
  CHATGPT_DIRECTORY_URL,
  localizedAlternates,
  localizedOpenGraph,
} from "@/lib/seo";

const pathname = "/ai/connect";
const card = "space-y-4 rounded-lg border border-border bg-card p-4 sm:p-6";
const action =
  "inline-flex min-h-12 items-center gap-2 rounded-lg border border-border px-4 py-2 text-sm font-semibold text-brand-navy hover:bg-ott-paper-strong focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring dark:text-foreground";

export async function generateMetadata({
  params,
}: {
  params: Promise<{ locale: string }>;
}): Promise<Metadata> {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: "AiConnect" });
  const title = t("title");
  const description = t("description");
  return {
    title,
    description,
    alternates: localizedAlternates(locale, pathname),
    openGraph: localizedOpenGraph(
      locale,
      pathname,
      `${title} | ottline`,
      description,
    ),
  };
}

export default async function AiConnectPage({
  searchParams,
}: {
  searchParams: Promise<{ ai_reconnect?: string }>;
}) {
  const fromFirstRecord = (await searchParams).ai_reconnect === "1";
  const t = await getTranslations("AiConnect");
  const endpoint = aiOrigin(await headers()) + AI_RESOURCE;
  return (
    <div className="v2-secondary-page space-y-6 py-10 text-foreground">
      <header className="space-y-2">
        <h1 className="text-2xl font-semibold">{t("title")}</h1>
        <p className="max-w-prose break-keep text-sm leading-relaxed text-muted-foreground">
          {t("description")}
        </p>
      </header>
      <section aria-labelledby="chatgpt-connection" className={card}>
        <h2 id="chatgpt-connection" className="text-lg font-semibold">
          {t("chatgptTitle")}
        </h2>
        <div className="max-w-prose space-y-3 break-keep text-sm leading-relaxed">
          <p>{t("chatgptIntro")}</p>
          <p>{t("chatgptConnect")}</p>
          <p>{t("chatgptAccess")}</p>
          <p className="text-muted-foreground">{t("chatgptLocale")}</p>
        </div>
        <a
          href={CHATGPT_DIRECTORY_URL}
          target="_blank"
          rel="noreferrer"
          className={action}
        >
          {t("chatgptLink")}
          <ExternalLink className="size-4 shrink-0" aria-hidden="true" />
        </a>
      </section>
      <section aria-labelledby="mcp-connection" className={card}>
        <h2 id="mcp-connection" className="text-lg font-semibold">
          {t("mcpTitle")}
        </h2>
        <p className="max-w-prose break-keep text-sm leading-relaxed">
          {t("mcpConnect")}
        </p>
        <code className="inline-block max-w-full select-all rounded-lg border border-border bg-ott-paper-strong p-3 text-sm [overflow-wrap:anywhere]">
          {endpoint}
        </code>
      </section>
      <div className="space-y-3 text-sm leading-relaxed">
        <p className="max-w-prose break-keep text-muted-foreground">
          {t("manage")}
        </p>
        <Link className={action} href={fromFirstRecord ? "/account?ai_reconnect=1" : "/account"}>
          {t("mySpaceLink")}
        </Link>
      </div>
    </div>
  );
}
