import type { Metadata } from "next";
import type { GuideDocument } from "./guides";
import {
  APP_STORE_URL,
  GOOGLE_PLAY_URL,
  localizedStoreUrls,
  MAC_APP_STORE_URL,
  MICROSOFT_STORE_URL,
} from "./store-acquisition.mjs";

export {
  APP_STORE_URL,
  GOOGLE_PLAY_URL,
  localizedStoreUrls,
  MAC_APP_STORE_URL,
  MICROSOFT_STORE_URL,
} from "./store-acquisition.mjs";

export const PUBLIC_ORIGIN = "https://ottline.app";
export const PUBLIC_LOCALES = ["ko", "en"] as const;
export const CHATGPT_DIRECTORY_URL =
  "https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec";
export const CHROME_WEB_STORE_URL =
  "https://chromewebstore.google.com/detail/achangjgnpbideilpolbohbkmmkmojpo";
export const EDGE_ADDONS_URL =
  "https://microsoftedge.microsoft.com/addons/detail/egghbkekjopgknhggoeiekgdooofihbo";
export const WHALE_STORE_URL =
  "https://store.whale.naver.com/detail/fdifiinpckjcafdndikchfhmkejhdfhc";

export type PublicLocale = (typeof PUBLIC_LOCALES)[number];

export function normalizePublicLocale(locale: string): PublicLocale {
  return locale === "en" ? "en" : "ko";
}

export function localizedPath(locale: string, pathname = "/") {
  const normalizedLocale = normalizePublicLocale(locale);
  const normalizedPath =
    pathname === "/" ? "" : `/${pathname.replace(/^\/+|\/+$/g, "")}`;

  if (normalizedLocale === "en") {
    return `/en${normalizedPath}`;
  }

  return normalizedPath || "/";
}

export function absoluteUrl(pathname: string) {
  return new URL(pathname, PUBLIC_ORIGIN).toString();
}

export function localizedUrl(locale: string, pathname = "/") {
  return absoluteUrl(localizedPath(locale, pathname));
}

export function localizedBrowserExtensionUrls(locale: string) {
  const language = normalizePublicLocale(locale);

  return {
    chrome: `${CHROME_WEB_STORE_URL}?hl=${language}`,
    edge: `${EDGE_ADDONS_URL}?hl=${language}`,
    whale: WHALE_STORE_URL,
  };
}

export function buildSoftwareApplicationSchema({
  locale,
  description,
}: {
  locale: string;
  description: string;
}) {
  const isEnglish = locale === "en";
  const storeUrls = localizedStoreUrls(locale);

  return {
    "@context": "https://schema.org",
    "@type": "SoftwareApplication",
    "@id": "https://ottline.app/#software-application",
    name: "ottline",
    alternateName: ["오티티라인", "오티티 라인"],
    url: localizedUrl(locale),
    description,
    inLanguage: isEnglish ? "en-US" : "ko-KR",
    applicationCategory: "LifestyleApplication",
    applicationSubCategory: "Entertainment",
    operatingSystem: ["Web", "Android", "iOS", "iPadOS", "macOS", "Windows"],
    sameAs: [
      GOOGLE_PLAY_URL,
      APP_STORE_URL,
      MAC_APP_STORE_URL,
      MICROSOFT_STORE_URL,
    ],
    installUrl: [
      storeUrls.googlePlay,
      storeUrls.appStore,
      storeUrls.macAppStore,
      storeUrls.microsoftStore,
    ],
    image: absoluteUrl("/brand/v2/app-icon-512.png"),
    screenshot: [
      absoluteUrl(`/pwa/v2-${isEnglish ? "en" : "ko"}-desktop.png`),
      absoluteUrl(`/pwa/v2-${isEnglish ? "en" : "ko"}-mobile.png`),
    ],
    offers: { "@type": "Offer", price: "0", priceCurrency: "KRW" },
    isAccessibleForFree: true,
    featureList: isEnglish
      ? [
          "Start movie, series, and book records without sign-up",
          "Private-by-default personal timeline with local-first storage",
          "Three optional feelings and date, place, and occasion records without star ratings",
          "Sync across web, mobile, and desktop by entering the record connection code from My space or a saved recovery card",
          "Read-only AI recommendations with ottline for ChatGPT and remote MCP",
          "CSV export",
        ]
      : [
          "가입 없이 시작하는 영화·시리즈·책 기록",
          "기본 비공개 개인 타임라인과 로컬 퍼스트 저장",
          "별점 부담 없는 세 가지 느낌과 날짜·장소·상황 기록",
          "내 공간이나 복구 카드의 기록 연결 코드 입력으로 웹·모바일·데스크톱 기기 동기화",
          "ChatGPT용 ottline 및 원격 MCP 읽기 전용 추천 연결",
          "CSV 내보내기",
        ],
  };
}

export function buildBrowserExtensionSchema({
  locale,
  description,
}: {
  locale: string;
  description: string;
}) {
  const isEnglish = locale === "en";
  const installUrls = localizedBrowserExtensionUrls(locale);

  return {
    "@context": "https://schema.org",
    "@type": "SoftwareApplication",
    "@id": "https://ottline.app/#browser-extension",
    name: isEnglish
      ? "ottline - Streaming Log Helper"
      : "ottline - OTT 기록 도우미",
    url: localizedUrl(locale, "/about"),
    description,
    inLanguage: isEnglish ? "en-US" : "ko-KR",
    applicationCategory: "EntertainmentApplication",
    applicationSubCategory: "BrowserExtension",
    operatingSystem: ["ChromeOS", "Windows", "macOS", "Linux"],
    browserRequirements: isEnglish
      ? "Requires a Chromium-based browser"
      : "Chromium 기반 브라우저 필요",
    // Update when the Chrome Web Store publishes a new version.
    softwareVersion: "0.1.0",
    sameAs: [CHROME_WEB_STORE_URL, EDGE_ADDONS_URL, WHALE_STORE_URL],
    installUrl: [installUrls.chrome, installUrls.edge, installUrls.whale],
    image: "https://ottline.app/icon.png",
    offers: { "@type": "Offer", price: "0", priceCurrency: "KRW" },
    isAccessibleForFree: true,
    featureList: isEnglish
      ? [
          "Read a title from a supported streaming detail page",
          "Prefill the ottline record form",
          "Save only after user review",
          "No automatic watch tracking",
        ]
      : [
          "지원하는 스트리밍 상세 페이지에서 제목 읽기",
          "ottline 기록 화면 미리 채우기",
          "사용자 확인 후 직접 저장",
          "자동 시청 추적 없음",
        ],
  };
}

export function localizedAlternates(
  locale: string,
  pathname = "/",
): NonNullable<Metadata["alternates"]> {
  return {
    canonical: localizedUrl(locale, pathname),
    languages: {
      ko: localizedUrl("ko", pathname),
      en: localizedUrl("en", pathname),
      "x-default": localizedUrl("ko", pathname),
    },
  };
}

export function localizedOpenGraph(
  locale: string,
  pathname: string,
  title: string,
  description: string,
): NonNullable<Metadata["openGraph"]> {
  const normalizedLocale = normalizePublicLocale(locale);

  return {
    title,
    description,
    url: localizedUrl(normalizedLocale, pathname),
    siteName: "ottline",
    locale: normalizedLocale === "ko" ? "ko_KR" : "en_US",
    alternateLocale: normalizedLocale === "ko" ? ["en_US"] : ["ko_KR"],
    type: "website",
    images: [
      {
        url: absoluteUrl("/brand/v2/og-image.png"),
        width: 1200,
        height: 630,
        alt: "ottline",
      },
    ],
  };
}

export function buildGuideStructuredData({
  locale,
  guide,
  hubTitle,
}: {
  locale: string;
  guide: Pick<
    GuideDocument,
    "slug" | "title" | "summary" | "image" | "updatedAt"
  >;
  hubTitle: string;
}) {
  const url = localizedUrl(locale, `/guide/${guide.slug}`);
  const organization = {
    "@type": "Organization",
    name: "ottline",
    url: localizedUrl(locale, "/about"),
  };

  return {
    "@context": "https://schema.org",
    "@graph": [
      {
        "@type": "Article",
        "@id": `${url}#article`,
        url,
        mainEntityOfPage: { "@type": "WebPage", "@id": url },
        headline: guide.title,
        description: guide.summary,
        inLanguage: normalizePublicLocale(locale) === "en" ? "en-US" : "ko-KR",
        image: [absoluteUrl(guide.image.src)],
        dateModified: `${guide.updatedAt}T00:00:00+09:00`,
        author: organization,
        publisher: organization,
      },
      {
        "@type": "BreadcrumbList",
        "@id": `${url}#breadcrumb`,
        itemListElement: [
          {
            "@type": "ListItem",
            position: 1,
            name: hubTitle,
            item: localizedUrl(locale, "/guide"),
          },
          {
            "@type": "ListItem",
            position: 2,
            name: guide.title,
            item: url,
          },
        ],
      },
    ],
  };
}

export const privateRouteMetadata: Metadata = {
  alternates: {
    canonical: null,
  },
  robots: {
    index: false,
    follow: false,
    googleBot: {
      index: false,
      follow: false,
    },
  },
};
