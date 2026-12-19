"use client";

import { type ReactNode, useEffect, useRef } from "react";
import {
  getNativeStorePlatform,
  isAppleStore,
  type StorePlatform,
} from "@/lib/store-acquisition.mjs";
import {
  browserStoreSurface,
  dismissStoreOffer,
  trackStoreCta,
} from "@/lib/storeAcquisition";

const aboutStoreAttribution = {
  placement: "about_platform_card",
  surface: "platform_card",
  campaign: "about_platform_card",
};
const sectionImpressions = new WeakMap<Element, Set<StorePlatform>>();

function trackImpression(link: HTMLAnchorElement, platform: StorePlatform) {
  // About can offer the same store above the complete platform list.
  const section = link.closest("section") ?? link;
  const impressions =
    sectionImpressions.get(section) ?? new Set<StorePlatform>();
  if (impressions.has(platform)) return;
  impressions.add(platform);
  sectionImpressions.set(section, impressions);
  void trackStoreCta(platform, "impression", aboutStoreAttribution);
}

/** Server-rendered href, with attribution only when the card is actually seen. */
export default function StoreCampaignLink({
  platform,
  href,
  className,
  testId = `about-${platform}-link`,
  children,
}: {
  platform: StorePlatform;
  href: string;
  className: string;
  testId?: string;
  children: ReactNode;
}) {
  const linkRef = useRef<HTMLAnchorElement>(null);

  useEffect(() => {
    const link = linkRef.current;
    if (!link) return;
    const observer = new IntersectionObserver((entries) => {
      if (!entries.some((entry) => entry.isIntersecting)) return;
      trackImpression(link, platform);
      observer.disconnect();
    });
    observer.observe(link);
    return () => observer.disconnect();
  }, [platform]);

  return (
    <a
      ref={linkRef}
      href={href}
      target="_blank"
      rel="noreferrer"
      className={className}
      data-store-platform={platform}
      data-testid={testId}
      onClick={(event) => {
        trackImpression(event.currentTarget, platform);
        void trackStoreCta(platform, "click", aboutStoreAttribution);
        if (
          isAppleStore(platform) &&
          getNativeStorePlatform(browserStoreSurface()) === platform
        ) {
          dismissStoreOffer(platform);
        }
      }}
    >
      {children}
    </a>
  );
}
