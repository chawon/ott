"use client";

import { useTranslations } from "next-intl";
import { useEffect, useRef, useState } from "react";
import { Link } from "@/i18n/routing";
import {
  requestBrowserInstall,
  useBrowserInstallPrompt,
} from "@/lib/browserInstallPrompt";
import {
  getInstallBannerMode,
  type StorePlatform,
} from "@/lib/store-acquisition.mjs";
import { browserStoreSurface } from "@/lib/storeAcquisition";
import StoreCampaignLink from "./StoreCampaignLink";

const installLabels = {
  "windows-store": "installWindows",
  "macos-appstore": "installMacos",
  "ios-appstore": "installIos",
  "android-play": "installAndroid",
  "browser-pwa": "installWeb",
} as const;
const action =
  "col-start-1 row-start-1 flex min-h-12 min-w-0 items-center justify-center rounded-lg border px-4 py-2 text-center text-sm font-semibold [overflow-wrap:anywhere] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring";
const primary = `${action} border-brand-navy/30 bg-ott-paper-strong text-brand-navy hover:bg-muted dark:border-border dark:text-foreground`;
const secondary = `${action} border-border bg-card hover:bg-muted`;

export default function AboutInstallOptions({
  storeLinks,
}: {
  storeLinks: Record<StorePlatform, string>;
}) {
  const t = useTranslations("About");
  const [mode, setMode] =
    useState<ReturnType<typeof getInstallBannerMode>>(null);
  const promptReady = useBrowserInstallPrompt();
  const webLink = useRef<HTMLAnchorElement>(null);
  useEffect(() => {
    const surface = browserStoreSurface();
    if (surface.displayMode === "browser")
      setMode(getInstallBannerMode(surface));
  }, []);

  const recommendation = mode === "browser-pwa" && !promptReady ? null : mode;
  const continueOnWeb = (
    <Link
      ref={webLink}
      href="/"
      className={recommendation ? secondary : primary}
    >
      {t("continueOnWeb")}
    </Link>
  );

  return (
    <div
      data-testid="about-install-options"
      data-install-mode={recommendation ?? "web"}
      className="grid gap-2 sm:grid-cols-2"
    >
      <div className="grid min-w-0">
        {/* Reserve the same space before and after detection, including wrapped labels. */}
        {[...Object.values(installLabels), "continueOnWeb" as const].map(
          (key) => (
            <span
              key={key}
              aria-hidden="true"
              className={`${action} invisible`}
            >
              {t(key)}
            </span>
          ),
        )}
        {recommendation === "browser-pwa" ? (
          <button
            type="button"
            className={primary}
            onClick={async () => {
              await requestBrowserInstall();
              webLink.current?.focus();
            }}
          >
            {t(installLabels[recommendation])}
          </button>
        ) : recommendation ? (
          <StoreCampaignLink
            platform={recommendation}
            href={storeLinks[recommendation]}
            className={primary}
            testId="about-recommended-store-link"
          >
            {t(installLabels[recommendation])}
          </StoreCampaignLink>
        ) : (
          continueOnWeb
        )}
      </div>
      <div className="grid min-w-0">
        {(["continueOnWeb", "seeOtherApps"] as const).map((key) => (
          <span key={key} aria-hidden="true" className={`${action} invisible`}>
            {t(key)}
          </span>
        ))}
        {recommendation ? (
          continueOnWeb
        ) : (
          <a href="#platforms" className={secondary}>
            {t("seeOtherApps")}
          </a>
        )}
      </div>
    </div>
  );
}
