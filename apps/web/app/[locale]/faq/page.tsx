import { ArrowRight } from "lucide-react";
import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Link } from "@/i18n/routing";
import {
  localizedAlternates,
  localizedOpenGraph,
  localizedUrl,
} from "@/lib/seo";

export async function generateMetadata({
  params,
}: {
  params: Promise<{ locale: string }>;
}): Promise<Metadata> {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: "FAQ" });

  return {
    title: t("title"),
    description: t("description"),
    alternates: localizedAlternates(locale, "/faq"),
    openGraph: localizedOpenGraph(
      locale,
      "/faq",
      `${t("title")} | ottline`,
      t("description"),
    ),
  };
}

export default async function FaqPage({
  params,
}: {
  params: Promise<{ locale: string }>;
}) {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: "FAQ" });

  const entries = ([1, 2, 3, 4, 5, 6, 7, 8] as const).map((number) => ({
    question: t(`q${number}`),
    answer: t.raw(`a${number}`) as string,
  }));

  const faqSchema = {
    "@context": "https://schema.org",
    "@type": "FAQPage",
    name: t("heading"),
    url: localizedUrl(locale, "/faq"),
    inLanguage: locale === "ko" ? "ko-KR" : "en-US",
    mainEntity: entries.map(({ question, answer }) => ({
      "@type": "Question",
      name: question,
      acceptedAnswer: {
        "@type": "Answer",
        text: answer.replace(/<[^>]*>/g, ""),
      },
    })),
  };
  const guideLinkClass =
    "inline-flex min-h-12 items-center gap-2 rounded-lg text-sm font-semibold text-brand-navy underline-offset-4 hover:underline focus-visible:outline-none focus-visible:ring-3 focus-visible:ring-ring/50 dark:text-foreground";

  return (
    <>
      <script
        type="application/ld+json"
        dangerouslySetInnerHTML={{
          __html: JSON.stringify(faqSchema).replace(/</g, "\\u003c"),
        }}
      />
      <div className="v2-secondary-page space-y-8 py-10">
        <section className="space-y-2">
          <h1 className="text-xl font-semibold">{t("heading")}</h1>
          <p className="text-sm text-muted-foreground">{t("description")}</p>
        </section>

        <div className="space-y-6">
          {entries.map(({ question, answer }) => (
            <div className="space-y-2" key={question}>
              <h2 className="text-lg font-bold">{question}</h2>
              <p
                className="text-sm leading-relaxed text-muted-foreground"
                dangerouslySetInnerHTML={{ __html: answer }}
              />
            </div>
          ))}
        </div>

        <section className="rounded-lg border border-border bg-card p-6">
          <h2 className="text-xl font-semibold">{t("guideTitle")}</h2>
          <p className="mt-2 text-sm leading-relaxed text-muted-foreground">
            {t("guideDesc")}
          </p>
          <div className="mt-3 flex flex-wrap gap-x-6">
            <Link href="/guide" className={guideLinkClass}>
              <span>{t("guideAction")}</span>
              <ArrowRight aria-hidden="true" className="h-4 w-4" />
            </Link>
            <Link href="/ai/connect" className={guideLinkClass}>
              <span>{t("aiConnectAction")}</span>
              <ArrowRight aria-hidden="true" className="h-4 w-4" />
            </Link>
          </div>
        </section>
      </div>
    </>
  );
}
