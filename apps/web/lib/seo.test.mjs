import assert from "node:assert/strict";
import test from "node:test";
import {
  APP_STORE_URL,
  buildBrowserExtensionSchema,
  buildSoftwareApplicationSchema,
  CHROME_WEB_STORE_URL,
  EDGE_ADDONS_URL,
  GOOGLE_PLAY_URL,
  localizedAlternates,
  localizedBrowserExtensionUrls,
  localizedOpenGraph,
  localizedPath,
  localizedStoreUrls,
  localizedUrl,
  MAC_APP_STORE_URL,
  MICROSOFT_STORE_URL,
  WHALE_STORE_URL,
} from "./seo.ts";

test("builds Korean default-locale and English prefixed paths", () => {
  assert.equal(localizedPath("ko"), "/");
  assert.equal(localizedPath("en"), "/en");
  assert.equal(localizedPath("ko", "/about"), "/about");
  assert.equal(localizedPath("en", "/about"), "/en/about");
});

test("builds self-canonical and reciprocal language alternates", () => {
  const alternates = localizedAlternates("en", "/faq");

  assert.equal(alternates.canonical, "https://ottline.app/en/faq");
  assert.deepEqual(alternates.languages, {
    ko: "https://ottline.app/faq",
    en: "https://ottline.app/en/faq",
    "x-default": "https://ottline.app/faq",
  });
});

test("normalizes query-free absolute URLs", () => {
  assert.equal(localizedUrl("ko", "/public/"), "https://ottline.app/public");
  assert.equal(localizedUrl("en", "guide"), "https://ottline.app/en/guide");
});

test("builds complete localized Open Graph metadata for child pages", () => {
  assert.deepEqual(
    localizedOpenGraph("en", "/faq", "FAQ | ottline", "Answers"),
    {
      title: "FAQ | ottline",
      description: "Answers",
      url: "https://ottline.app/en/faq",
      siteName: "ottline",
      locale: "en_US",
      alternateLocale: ["ko_KR"],
      type: "website",
      images: [
        {
          url: "https://ottline.app/brand/v2/og-image.png",
          width: 1200,
          height: 630,
          alt: "ottline",
        },
      ],
    },
  );
});

test("links the software entity to localized official install pages", () => {
  assert.deepEqual(localizedStoreUrls("ko"), {
    googlePlay: `${GOOGLE_PLAY_URL}&hl=ko&gl=KR`,
    appStore: "https://apps.apple.com/kr/app/ottline/id6780318110",
    macAppStore: "https://apps.apple.com/kr/app/id6780318110?platform=mac",
    microsoftStore: `${MICROSOFT_STORE_URL}?hl=ko-kr&gl=KR`,
  });
  assert.deepEqual(localizedStoreUrls("en"), {
    googlePlay: `${GOOGLE_PLAY_URL}&hl=en`,
    appStore: APP_STORE_URL,
    macAppStore: MAC_APP_STORE_URL,
    microsoftStore: `${MICROSOFT_STORE_URL}?hl=en-us&gl=US`,
  });

  const schema = buildSoftwareApplicationSchema({
    locale: "ko",
    description: "영화와 책을 기록하는 개인 타임라인",
  });

  assert.equal(schema["@id"], "https://ottline.app/#software-application");
  assert.equal(schema.name, "ottline");
  assert.deepEqual(schema.alternateName, ["오티티라인", "오티티 라인"]);
  assert.deepEqual(schema.featureList, [
    "가입 없이 시작하는 영화·시리즈·책 기록",
    "기본 비공개 개인 타임라인과 로컬 퍼스트 저장",
    "별점 부담 없는 세 가지 느낌과 날짜·장소·상황 기록",
    "내 공간이나 복구 카드의 기록 연결 코드 입력으로 웹·모바일·데스크톱 기기 동기화",
    "ChatGPT용 ottline 및 원격 MCP 읽기 전용 추천 연결",
    "CSV 내보내기",
  ]);
  const english = buildSoftwareApplicationSchema({
    locale: "en",
    description: "A personal timeline for movies and books",
  });
  assert.deepEqual(english.featureList, [
    "Start movie, series, and book records without sign-up",
    "Private-by-default personal timeline with local-first storage",
    "Three optional feelings and date, place, and occasion records without star ratings",
    "Sync across web, mobile, and desktop by entering the record connection code from My space or a saved recovery card",
    "Read-only AI recommendations with ottline for ChatGPT and remote MCP",
    "CSV export",
  ]);
  assert.deepEqual(schema.operatingSystem, [
    "Web",
    "Android",
    "iOS",
    "iPadOS",
    "macOS",
    "Windows",
  ]);
  assert.deepEqual(schema.sameAs, [
    GOOGLE_PLAY_URL,
    APP_STORE_URL,
    MAC_APP_STORE_URL,
    MICROSOFT_STORE_URL,
  ]);
  assert.deepEqual(schema.installUrl, [
    `${GOOGLE_PLAY_URL}&hl=ko&gl=KR`,
    "https://apps.apple.com/kr/app/ottline/id6780318110",
    "https://apps.apple.com/kr/app/id6780318110?platform=mac",
    `${MICROSOFT_STORE_URL}?hl=ko-kr&gl=KR`,
  ]);
});

test("describes the browser extension as its own localized software entity", () => {
  assert.deepEqual(localizedBrowserExtensionUrls("en"), {
    chrome: `${CHROME_WEB_STORE_URL}?hl=en`,
    edge: `${EDGE_ADDONS_URL}?hl=en`,
    whale: WHALE_STORE_URL,
  });

  const schema = buildBrowserExtensionSchema({
    locale: "ko",
    description: "작품 제목을 ottline 기록 화면으로 이어주는 도우미",
  });
  assert.equal(schema["@id"], "https://ottline.app/#browser-extension");
  assert.equal(schema.name, "ottline - OTT 기록 도우미");
  assert.equal(schema.softwareVersion, "0.1.0");
  assert.ok(schema.featureList.includes("ottline 기록 화면 미리 채우기"));
  assert.deepEqual(schema.sameAs, [
    CHROME_WEB_STORE_URL,
    EDGE_ADDONS_URL,
    WHALE_STORE_URL,
  ]);
  assert.deepEqual(schema.installUrl, [
    `${CHROME_WEB_STORE_URL}?hl=ko`,
    `${EDGE_ADDONS_URL}?hl=ko`,
    WHALE_STORE_URL,
  ]);
});
