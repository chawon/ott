import {
  Apple,
  ArrowRight,
  ExternalLink,
  Globe,
  Laptop,
  type LucideIcon,
  MessageCircle,
  MonitorDown,
  Puzzle,
  Smartphone,
  Store,
} from "lucide-react";
import type { Metadata } from "next";
import Image from "next/image";
import { useLocale, useTranslations } from "next-intl";
import { getTranslations } from "next-intl/server";
import AboutInstallOptions from "@/components/AboutInstallOptions";
import BrowserExtensionJsonLd from "@/components/BrowserExtensionJsonLd";
import SoftwareApplicationJsonLd from "@/components/SoftwareApplicationJsonLd";
import StoreCampaignLink from "@/components/StoreCampaignLink";
import { Link as IntlLink } from "@/i18n/routing";
import { buildGooglePlayStoreUrl } from "@/lib/android-acquisition.mjs";
import {
  CHATGPT_DIRECTORY_URL,
  localizedAlternates,
  localizedBrowserExtensionUrls,
  localizedOpenGraph,
  localizedStoreUrls,
} from "@/lib/seo";
import {
  buildNativeStoreUrl,
  type StorePlatform,
} from "@/lib/store-acquisition.mjs";

type PlatformLink = {
  href: string;
  label: string;
  external: boolean;
  icon: LucideIcon;
  storePlatform?: StorePlatform;
};

type PlatformItem = {
  title: string;
  description: string;
  icon: LucideIcon;
  links?: PlatformLink[];
};

export async function generateMetadata({
  params,
}: {
  params: Promise<{ locale: string }>;
}): Promise<Metadata> {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: "About" });

  return {
    title: t("title"),
    itunes: { appId: "6780318110" },
    description: t("description"),
    alternates: localizedAlternates(locale, "/about"),
    openGraph: localizedOpenGraph(
      locale,
      "/about",
      `${t("title")} | ottline`,
      t("description"),
    ),
  };
}

export default function AboutPage() {
  const locale = useLocale();
  const tAbout = useTranslations("About");
  const storeUrls = localizedStoreUrls(locale);
  const aboutStoreLinks = {
    "android-play": buildGooglePlayStoreUrl({
      baseUrl: storeUrls.googlePlay,
      campaign: "about_page",
      content: "platform_card",
    }),
    "ios-appstore": storeUrls.appStore,
    "macos-appstore": storeUrls.macAppStore,
    "windows-store": buildNativeStoreUrl({
      platform: "windows-store",
      locale,
      campaign: "about_platform_card",
    }),
  } satisfies Record<StorePlatform, string>;
  const browserExtensionUrls = localizedBrowserExtensionUrls(locale);
  const extensionLinks = [
    {
      href: browserExtensionUrls.chrome,
      label: tAbout("platformExtensionChromeLink"),
    },
    {
      href: browserExtensionUrls.edge,
      label: tAbout("platformExtensionEdgeLink"),
    },
    {
      href: browserExtensionUrls.whale,
      label: tAbout("platformExtensionWhaleLink"),
    },
  ];
  const guideLinks = [
    {
      href: "/guide/ott-watch-log",
      label: tAbout("guideOttWatchAction"),
    },
    {
      href: "/guide/movie-series-log",
      label: tAbout("guideMovieSeriesAction"),
    },
    {
      href: "/guide/book-log",
      label: tAbout("guideBookAction"),
    },
  ] as const;
  const platforms: PlatformItem[] = [
    {
      title: tAbout("platformWebTitle"),
      description: tAbout("platformWebDesc"),
      icon: Globe,
      links: [
        {
          href: "/",
          label: tAbout("platformWebLink"),
          external: false,
          icon: Globe,
        },
      ],
    },
    {
      title: tAbout("platformAndroidTitle"),
      description: tAbout("platformAndroidDesc"),
      icon: Smartphone,
      links: [
        {
          href: aboutStoreLinks["android-play"],
          label: tAbout("platformAndroidLink"),
          external: true,
          icon: Store,
        },
      ],
    },
    {
      title: tAbout("platformIosTitle"),
      description: tAbout("platformIosDesc"),
      icon: Apple,
      links: [
        {
          href: aboutStoreLinks["ios-appstore"],
          storePlatform: "ios-appstore",
          label: tAbout("platformIosLink"),
          external: true,
          icon: Store,
        },
      ],
    },
    {
      title: tAbout("platformMacosTitle"),
      description: tAbout("platformMacosDesc"),
      icon: Laptop,
      links: [
        {
          href: aboutStoreLinks["macos-appstore"],
          storePlatform: "macos-appstore",
          label: tAbout("platformMacosLink"),
          external: true,
          icon: Store,
        },
      ],
    },
    {
      title: tAbout("platformWindowsTitle"),
      description: tAbout("platformWindowsDesc"),
      icon: MonitorDown,
      links: [
        {
          href: aboutStoreLinks["windows-store"],
          storePlatform: "windows-store",
          label: tAbout("platformWindowsLink"),
          external: true,
          icon: Store,
        },
      ],
    },
    {
      title: tAbout("platformChatgptTitle"),
      description: tAbout("platformChatgptDesc"),
      icon: MessageCircle,
      links: [
        {
          href: CHATGPT_DIRECTORY_URL,
          label: tAbout("platformChatgptLink"),
          external: true,
          icon: MessageCircle,
        },
        {
          href: "/ai/connect",
          label: tAbout("platformChatgptGuideLink"),
          external: false,
          icon: ArrowRight,
        },
      ],
    },
  ];

  return (
    <>
      <SoftwareApplicationJsonLd
        locale={locale}
        description={tAbout("description")}
      />
      <BrowserExtensionJsonLd
        locale={locale}
        description={tAbout("platformExtensionDesc")}
      />
      <div className="v2-secondary-page space-y-10 py-10 text-foreground">
        <section className="space-y-2">
          <h1 className="text-xl font-semibold">{tAbout("subtitle")}</h1>
          <p className="text-sm leading-relaxed text-muted-foreground">
            {tAbout("description")}
          </p>
        </section>

        <section className="rounded-3xl border border-[#1E4D8C]/20 bg-ott-paper-strong p-6 text-foreground dark:border-border">
          <h2 className="text-lg font-semibold text-[#1E4D8C] dark:text-foreground">
            {tAbout("pairingHighlightTitle")}
          </h2>
          <p className="mt-2 text-sm leading-relaxed text-muted-foreground">
            {tAbout("pairingHighlightDesc")}
          </p>
        </section>

        <section aria-labelledby="platforms-title" className="space-y-6">
          <div className="space-y-2">
            <h2
              id="platforms-title"
              className="border-b border-border pb-2 text-xl font-semibold"
            >
              {tAbout("platformsTitle")}
            </h2>
            <p className="text-sm leading-relaxed text-muted-foreground">
              {tAbout("platformsDesc")}
            </p>
          </div>
          <AboutInstallOptions storeLinks={aboutStoreLinks} />
          <div
            id="platforms"
            tabIndex={-1}
            className="scroll-mt-20 grid gap-4 sm:grid-cols-2"
          >
            {platforms.map((platform, index) => {
              const PlatformIcon = platform.icon;

              return (
                <article
                  key={platform.title}
                  className="rounded-lg border border-border bg-card p-5"
                >
                  <div className="flex items-center justify-between gap-3">
                    <div className="text-xs font-semibold tracking-[0.18em] text-muted-foreground">
                      {String(index + 1).padStart(2, "0")}
                    </div>
                    <div className="flex h-9 w-9 items-center justify-center rounded-xl border border-border bg-background text-foreground">
                      <PlatformIcon aria-hidden="true" className="h-4 w-4" />
                    </div>
                  </div>
                  <h3 className="mt-3 font-medium">{platform.title}</h3>
                  <p className="mt-2 text-sm leading-relaxed text-muted-foreground">
                    {platform.description}
                  </p>
                  {platform.links ? (
                    <div className="mt-4 flex flex-wrap gap-2">
                      {platform.links.map((link) => {
                        const LinkIcon = link.icon;
                        const content = (
                          <>
                            <LinkIcon
                              aria-hidden="true"
                              className="size-3.5 shrink-0"
                            />
                            <span className="min-w-0 [overflow-wrap:anywhere]">
                              {link.label}
                            </span>
                            {link.external ? (
                              <ExternalLink
                                aria-hidden="true"
                                className="size-3 shrink-0"
                              />
                            ) : null}
                          </>
                        );
                        const className =
                          "inline-flex min-h-12 min-w-0 items-center gap-1.5 rounded-lg border border-border bg-background px-3 py-2 text-sm font-medium text-foreground transition-colors hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring";
                        return link.storePlatform ? (
                          <StoreCampaignLink
                            key={link.href}
                            platform={link.storePlatform}
                            href={link.href}
                            className={className}
                          >
                            {content}
                          </StoreCampaignLink>
                        ) : link.external ? (
                          <a
                            key={link.href}
                            href={link.href}
                            target="_blank"
                            rel="noreferrer"
                            className={className}
                          >
                            {content}
                          </a>
                        ) : (
                          <IntlLink
                            key={link.href}
                            href={link.href}
                            className={className}
                          >
                            {content}
                          </IntlLink>
                        );
                      })}
                    </div>
                  ) : null}
                </article>
              );
            })}
          </div>
        </section>

        <section className="space-y-4">
          <h2 className="border-b border-border pb-2 text-lg font-semibold">
            {tAbout("companionToolsTitle")}
          </h2>
          <article className="rounded-lg border border-border bg-card p-4 sm:p-5">
            <h3 className="flex items-center gap-2 font-medium">
              <Puzzle className="size-4 shrink-0" aria-hidden="true" />
              {tAbout("platformExtensionTitle")}
            </h3>
            <p className="mt-2 text-sm leading-relaxed text-muted-foreground">
              {tAbout("platformExtensionDesc")}
            </p>
            <div className="mt-2 flex flex-wrap gap-x-4">
              {extensionLinks.map(({ href, label }) => (
                <a
                  key={href}
                  href={href}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex min-h-10 items-center gap-1.5 rounded-lg text-sm text-brand-navy underline underline-offset-2 dark:text-foreground"
                >
                  {label}
                  <ExternalLink className="size-3" aria-hidden="true" />
                </a>
              ))}
            </div>
          </article>
        </section>

        <section className="space-y-6">
          <h2 className="border-b border-border pb-2 text-xl font-semibold">
            {tAbout("howToUseTitle")}
          </h2>
          <div className="grid gap-6">
            <div className="flex gap-4">
              <div className="flex-shrink-0 w-8 h-8 rounded-full bg-neutral-900 text-white flex items-center justify-center font-bold">
                1
              </div>
              <div>
                <h3 className="font-medium">{tAbout("step1Title")}</h3>
                <p className="text-sm text-muted-foreground">
                  {tAbout("step1Desc")}
                </p>
              </div>
            </div>
            <div className="flex gap-4">
              <div className="flex-shrink-0 w-8 h-8 rounded-full bg-neutral-900 text-white flex items-center justify-center font-bold">
                2
              </div>
              <div>
                <h3 className="font-medium">{tAbout("step2Title")}</h3>
                <p className="text-sm text-muted-foreground">
                  {tAbout("step2Desc")}
                </p>
              </div>
            </div>
            <div className="flex gap-4">
              <div className="flex-shrink-0 w-8 h-8 rounded-full bg-neutral-900 text-white flex items-center justify-center font-bold">
                3
              </div>
              <div>
                <h3 className="font-medium">{tAbout("step3Title")}</h3>
                <p className="text-sm text-muted-foreground">
                  {tAbout("step3Desc")}
                </p>
              </div>
            </div>
          </div>
        </section>

        <section className="space-y-6">
          <h2 className="border-b border-border pb-2 text-xl font-semibold">
            {tAbout("moreTipsTitle")}
          </h2>
          <div className="grid gap-6">
            <div className="flex gap-4">
              <div className="flex-shrink-0 w-8 h-8 rounded-full bg-neutral-900 text-white flex items-center justify-center font-bold">
                +
              </div>
              <div>
                <h3 className="font-medium">{tAbout("tip1Title")}</h3>
                <p className="text-sm text-muted-foreground">
                  {tAbout("tip1Desc")}
                </p>
              </div>
            </div>
            <div className="flex gap-4">
              <div className="flex-shrink-0 w-8 h-8 rounded-full bg-neutral-900 text-white flex items-center justify-center font-bold">
                +
              </div>
              <div>
                <h3 className="font-medium">{tAbout("tip2Title")}</h3>
                <p className="text-sm text-muted-foreground">
                  {tAbout("tip2Desc")}
                </p>
              </div>
            </div>
            <div className="flex gap-4">
              <div className="flex-shrink-0 w-8 h-8 rounded-full bg-neutral-900 text-white flex items-center justify-center font-bold">
                +
              </div>
              <div>
                <h3 className="font-medium">{tAbout("tip3Title")}</h3>
                <p className="text-sm text-muted-foreground">
                  {tAbout("tip3Desc")}
                </p>
                <div className="mt-4 grid gap-4 sm:grid-cols-2">
                  <figure className="space-y-2">
                    <Image
                      src="/og/share-card?sample=video"
                      alt={tAbout("exampleVideo")}
                      className="w-full rounded-2xl border border-border bg-muted/40"
                      width={1200}
                      height={630}
                    />
                    <figcaption className="text-xs text-muted-foreground">
                      {tAbout("exampleVideo")}
                    </figcaption>
                  </figure>
                  <figure className="space-y-2">
                    <Image
                      src="/og/share-card?sample=book"
                      alt={tAbout("exampleBook")}
                      className="w-full rounded-2xl border border-border bg-muted/40"
                      width={1200}
                      height={630}
                    />
                    <figcaption className="text-xs text-muted-foreground">
                      {tAbout("exampleBook")}
                    </figcaption>
                  </figure>
                </div>
              </div>
            </div>
          </div>
        </section>

        <section className="rounded-lg border border-border bg-card p-6">
          <h2 className="text-xl font-semibold">{tAbout("guideTitle")}</h2>
          <p className="mt-2 text-sm leading-relaxed text-muted-foreground">
            {tAbout("guideDesc")}
          </p>
          <ul className="mt-4 grid gap-2">
            {guideLinks.map((guideLink) => (
              <li key={guideLink.href}>
                <IntlLink
                  href={guideLink.href}
                  className="inline-flex min-h-11 w-full items-center justify-between gap-3 rounded-lg border border-border bg-background px-4 py-2.5 text-sm font-semibold text-brand-navy transition-colors hover:bg-muted/50 focus-visible:outline-none focus-visible:ring-3 focus-visible:ring-ring/50 dark:text-foreground"
                >
                  <span>{guideLink.label}</span>
                  <ArrowRight aria-hidden="true" className="h-4 w-4" />
                </IntlLink>
              </li>
            ))}
          </ul>
          <IntlLink
            href="/guide"
            className="mt-3 inline-flex min-h-11 items-center gap-2 rounded-lg text-sm font-semibold text-brand-navy underline-offset-4 hover:underline focus-visible:outline-none focus-visible:ring-3 focus-visible:ring-ring/50 dark:text-foreground"
          >
            <span>{tAbout("guideAction")}</span>
            <ArrowRight aria-hidden="true" className="h-4 w-4" />
          </IntlLink>
        </section>

        <section className="rounded-2xl border border-border bg-muted/60 p-6 italic text-muted-foreground">
          {tAbout("closing")}
        </section>
      </div>
    </>
  );
}
