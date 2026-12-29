import assert from "node:assert/strict";

const base = new URL(process.env.WEB_RUNTIME_URL ?? "http://127.0.0.1:3000");
const origin = "https://ottline.app";
const chatgptDirectory =
  "https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec";
const previousChatgptCopy =
  /ChatGPT 공식 앱|official ChatGPT app|기록 연결 코드를 연결해|connect your record connection code|next-watch/i;
assert.ok(
  base.protocol === "http:" &&
    ["127.0.0.1", "localhost", "[::1]"].includes(base.hostname),
  "SEO runtime checks must use a local server",
);

function decode(value) {
  return value.replace(/&(?:amp|quot|lt|gt|#39|#x27);/g, (entity) => {
    return {
      "&amp;": "&",
      "&quot;": '"',
      "&lt;": "<",
      "&gt;": ">",
      "&#39;": "'",
      "&#x27;": "'",
    }[entity];
  });
}

function attributes(source) {
  return Object.fromEntries(
    [...source.matchAll(/([\w:-]+)=(?:"([^"]*)"|'([^']*)')/g)].map((match) => [
      match[1].toLowerCase(),
      decode(match[2] ?? match[3]),
    ]),
  );
}

function tags(html, name) {
  return [...html.matchAll(new RegExp(`<${name}\\b([^>]*)>`, "gi"))].map(
    (match) => attributes(match[1]),
  );
}

function jsonLd(html) {
  return [...html.matchAll(/<script\b([^>]*)>([\s\S]*?)<\/script>/gi)]
    .filter((script) => attributes(script[1]).type === "application/ld+json")
    .map((script) => JSON.parse(script[2]));
}

async function request(pathname, expectedStatus = 200) {
  const response = await fetch(new URL(pathname, base), {
    redirect: "manual",
    headers: {
      "User-Agent": "Googlebot",
      Accept: "text/html,application/xhtml+xml",
      "Accept-Language":
        pathname === "/en" || pathname.startsWith("/en/") ? "en" : "ko",
    },
    signal: AbortSignal.timeout(20_000),
  });
  assert.equal(
    response.status,
    expectedStatus,
    `${pathname}: HTTP ${response.status} ${response.headers.get("location") ?? ""}`,
  );
  return response;
}

const sitemapResponse = await request("/sitemap.xml");
assert.match(sitemapResponse.headers.get("content-type"), /xml/);
const sitemap = await sitemapResponse.text();
const entries = [...sitemap.matchAll(/<url>([\s\S]*?)<\/url>/g)].map(
  (match) => ({
    url: decode(match[1].match(/<loc>([^<]+)<\/loc>/)[1]),
    lastmod: match[1].match(/<lastmod>([^<]+)<\/lastmod>/)?.[1],
    alternates: tags(match[1], "xhtml:link"),
  }),
);
assert.equal(entries.length, 21, "Sitemap contains only the 21 public URLs");
assert.equal(new Set(entries.map((entry) => entry.url)).size, entries.length);
for (const path of ["/ai/connect", "/en/ai/connect", "/chatgpt", "/faq", "/en/faq"]) {
  assert.ok(entries.some((entry) => entry.url === origin + path), path);
}

const checkedImages = new Set();
const guideDates = { ko: [], en: [] };
let articles = 0;
for (const entry of entries) {
  const url = new URL(entry.url);
  assert.equal(url.origin, origin);
  assert.equal(url.search, "");
  assert.equal(url.hash, "");
  const pathname = url.pathname;
  const english = pathname === "/en" || pathname.startsWith("/en/");
  const locale = english ? "en" : "ko";
  const localPath = english ? pathname.slice(3) || "/" : pathname;
  const response = await request(pathname);
  const html = await response.text();
  const head = html.split("</head>")[0];
  const links = tags(head, "link");
  const metadata = tags(head, "meta");
  const meta = (key) =>
    metadata.find((tag) => tag.name === key || tag.property === key)?.content;

  assert.equal(
    links.find((tag) => tag.rel === "canonical")?.href,
    entry.url,
    `${pathname}: self-canonical`,
  );
  assert.equal(meta("og:url"), entry.url, `${pathname}: OG canonical`);
  assert.doesNotMatch(
    `${meta("robots") ?? ""} ${response.headers.get("x-robots-tag") ?? ""}`,
    /noindex/i,
  );
  const title = decode(head.match(/<title>([^<]*)<\/title>/)[1]);
  assert.equal(
    meta("og:title"),
    title,
    `${pathname}: OG title matches the page`,
  );
  assert.equal(
    meta("twitter:title"),
    title,
    `${pathname}: Twitter title matches the page`,
  );
  assert.equal(
    meta("twitter:description"),
    meta("og:description"),
    `${pathname}: per-page Twitter description`,
  );

  if (
    localPath === "/about" ||
    localPath === "/guide" ||
    localPath.startsWith("/guide/")
  ) {
    const publicMarkup = html.replace(
      /<script\b[^>]*>[\s\S]*?<\/script>/gi,
      "",
    );
    const structuredData = jsonLd(html);
    if (localPath === "/about") {
      const application = structuredData.find(
        (data) => data["@id"] === `${origin}/#software-application`,
      );
      assert.equal(application?.name, "ottline");
      assert.deepEqual(application.alternateName, [
        "오티티라인",
        "오티티 라인",
      ]);
      assert.equal(application.description, meta("description"));
      assert.equal(application.description, meta("og:description"));
      assert.match(
        application.description,
        english
          ? /connect ottline in ChatGPT for recommendations from your timeline/
          : /ChatGPT용 ottline을 연결해 다음 볼 작품이나 읽을 책도 추천/,
      );
      assert.doesNotMatch(application.description, /Toss|토스/);
      assert.equal(application.featureList.length, 6);
      assert.match(application.featureList[3], english ? /My space.*recovery card/ : /내 공간.*복구 카드/);
      assert.match(application.featureList[4], english ? /Read-only.*remote MCP/ : /MCP 읽기 전용/);
      const extension = structuredData.find(
        (data) => data["@id"] === `${origin}/#browser-extension`,
      );
      assert.equal(extension?.softwareVersion, "0.1.0");
      const platformCard = publicMarkup
        .match(/<article\b[^>]*>[\s\S]*?<\/article>/g)
        ?.find((article) => article.includes(chatgptDirectory));
      assert.ok(platformCard, `${pathname}: the ChatGPT platform card`);
      const cardLinks = tags(platformCard, "a");
      assert.deepEqual(
        cardLinks.map((link) => link.href),
        [chatgptDirectory, english ? "/en/ai/connect" : "/ai/connect"],
      );
      assert.equal(cardLinks[0].target, "_blank");
      assert.equal(cardLinks[0].rel, "noreferrer");
      assert.match(
        platformCard,
        english
          ? /ottline for ChatGPT.*record connection code on the ottline approval page.*what to watch or read next.*read-only.*Notes, places, and occasions are shared only if you opt in/
          : /ChatGPT용 ottline.*ottline 승인 화면에 기록 연결 코드를 입력하면.*다음 볼 작품이나 읽을 책.*읽기 전용.*메모·장소·상황은 직접 동의한 경우에만 공유돼요/,
      );
      assert.doesNotMatch(publicMarkup, previousChatgptCopy);
      assert.doesNotMatch(
        publicMarkup,
        /minion\.toss\.im|Toss in-app|토스 인앱/i,
      );
    } else {
      assert.doesNotMatch(
        publicMarkup,
        /chat\s*gpt/i,
        `${pathname}: general recording guides exclude ChatGPT promotion`,
      );
      for (const data of structuredData) {
        assert.doesNotMatch(
          JSON.stringify(data),
          /chat\s*gpt/i,
          `${pathname}: structured guidance excludes ChatGPT promotion`,
        );
      }
    }
  }

  if (pathname !== "/chatgpt") {
    assert.match(html, new RegExp(`<html[^>]*lang="${locale}"`));
    assert.equal(meta("twitter:card"), "summary_large_image");
    const koUrl = `${origin}${localPath}`;
    const enUrl = `${origin}/en${localPath === "/" ? "" : localPath}`;
    const expected = { ko: koUrl, en: enUrl, "x-default": koUrl };
    for (const [language, href] of Object.entries(expected)) {
      assert.equal(
        links.find((tag) => tag.hreflang === language)?.href,
        href,
        `${pathname}: HTML ${language}`,
      );
      assert.equal(
        entry.alternates.find((tag) => tag.hreflang === language)?.href,
        href,
        `${pathname}: XML ${language}`,
      );
    }
    assert.equal(
      meta("twitter:image"),
      meta("og:image"),
      `${pathname}: matching social image`,
    );
    const image = new URL(meta("og:image"));
    assert.equal(image.origin, origin);
    if (!checkedImages.has(image.pathname)) {
      const imageResponse = await request(image.pathname);
      assert.match(imageResponse.headers.get("content-type"), /^image\//);
      assert.ok((await imageResponse.arrayBuffer()).byteLength > 1000);
      checkedImages.add(image.pathname);
    }
    if (!localPath.startsWith("/guide/")) {
      assert.equal(
        image.pathname,
        "/brand/v2/og-image.png",
        `${pathname}: current brand image`,
      );
    }
  }

  if (localPath === "/" || localPath === "/about") {
    assert.equal(
      Date.parse(entry.lastmod),
      Date.parse(
        localPath === "/about"
          ? "2026-12-19T00:00:00+09:00"
          : "2026-12-03T00:00:00+09:00",
      ),
      `${pathname}: reflects the public search update`,
    );
  }
  if (localPath === "/faq") {
    assert.equal(
      Date.parse(entry.lastmod),
      Date.parse("2026-12-21T00:00:00+09:00"),
      `${pathname}: reflects the FAQ content revision`,
    );
    const faq = jsonLd(html).find((data) => data["@type"] === "FAQPage");
    assert.equal(faq?.url, entry.url);
    assert.equal(faq.inLanguage, english ? "en-US" : "ko-KR");
    const body = html.replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, "");
    const questions = [...body.matchAll(/<h2\b[^>]*>(Q\.[^<]*)<\/h2>\s*<p\b([^>]*)>([\s\S]*?)<\/p>/g)];
    assert.equal(questions.length, 8);
    const visibleQuestions = questions.map(([, question, attrs, answer]) => {
      assert.ok(attributes(attrs).class.split(" ").includes("text-muted-foreground"));
      return {
        "@type": "Question",
        name: decode(question),
        acceptedAnswer: { "@type": "Answer", text: decode(answer.replace(/<[^>]*>/g, "")) },
      };
    });
    assert.deepEqual(faq.mainEntity, visibleQuestions);
    assert.match(faq.mainEntity[6].acceptedAnswer.text, english
      ? /story ticket.*send a share card image yourself.*alone doesn’t send/
      : /이야기 티켓.*공유 카드.*저장하는 것만으로는 다른 사람에게 전송되지 않아요/);
    assert.match(faq.mainEntity[7].acceptedAnswer.text, english
      ? /off by default.*My space before copying.*ottline approval page when connecting/
      : /기본 제외.*내 공간에서 복사 전에.*ottline 승인 화면에서 직접 선택/);
    assert.ok(tags(body, "a").some((tag) => tag.href === (english ? "/en/ai/connect" : "/ai/connect")));
    assert.doesNotMatch(JSON.stringify(faq), /토스 인앱|Toss in-app|Claude/i);
  }
  if (localPath === "/ai/connect") {
    assert.equal(
      Date.parse(entry.lastmod),
      Date.parse("2026-12-19T00:00:00+09:00"),
      `${pathname}: reflects the AI connection guide revision`,
    );
  }
  if (localPath === "/about") {
    const storeLink = tags(html, "a").find(
      (tag) => tag["data-testid"] === "about-windows-store-link",
    );
    assert.ok(storeLink, `${pathname}: server-rendered Windows store link`);
    const storeUrl = new URL(storeLink.href);
    assert.equal(storeUrl.origin, "https://apps.microsoft.com");
    assert.equal(storeUrl.pathname, "/detail/9nsvnzgdmgf5");
    assert.equal(storeUrl.searchParams.get("cid"), "about_platform_card");
    assert.equal(storeUrl.searchParams.get("hl"), english ? "en-us" : "ko-kr");
    assert.equal(storeUrl.searchParams.get("gl"), english ? "US" : "KR");
    assert.deepEqual([...storeUrl.searchParams.keys()].sort(), [
      "cid",
      "gl",
      "hl",
    ]);
    assert.match(html, /Windows 11/);
    assert.match(html, /Ctrl\+Shift\+O/);
    assert.doesNotMatch(html, /Ctrl\+Alt\+O/);
    const companionSection = html
      .match(/<section\b[^>]*>[\s\S]*?<\/section>/g)
      ?.find((section) =>
        section.includes(english ? "Companion tools" : "보조 도구"),
      );
    assert.ok(
      companionSection,
      `${pathname}: a separate companion tools section`,
    );
    for (const label of ["Chrome Web Store", "Edge Add-ons", "Whale Store"]) {
      assert.ok(companionSection.includes(label), `${pathname}: ${label} link`);
    }
    assert.doesNotMatch(
      html,
      /same web app is also available through Microsoft Store packaging|같은 웹 앱을 Microsoft Store 배포 형태/,
    );
    const appStore = tags(html, "a").find((tag) =>
      tag.href?.startsWith("https://apps.apple.com/"),
    );
    assert.equal(
      new URL(appStore.href).search,
      "",
      "iPhone/iPad listing remains a direct store link",
    );
    const macAppStore = tags(html, "a").find((tag) => {
      if (!tag.href?.startsWith("https://apps.apple.com/")) return false;
      return new URL(tag.href).searchParams.get("platform") === "mac";
    });
    assert.ok(macAppStore, `${pathname}: server-rendered Mac App Store link`);
    const macStoreUrl = new URL(macAppStore.href);
    assert.match(macStoreUrl.pathname, /\/id6780318110$/);
    assert.deepEqual([...macStoreUrl.searchParams.keys()], ["platform"]);
    assert.match(html, /iPhone/);
    assert.match(html, /iPad/);
    assert.match(html, /macOS/);
    assert.equal(
      meta("apple-itunes-app"),
      "app-id=6780318110",
      "About supplies the official Apple Smart App Banner",
    );
  }
  if (localPath !== "/about")
    assert.equal(
      meta("apple-itunes-app"),
      undefined,
      "Recording and guide pages use only owned site prompts",
    );
  if (localPath.startsWith("/guide/")) {
    const script = [
      ...html.matchAll(/<script\b([^>]*)>([\s\S]*?)<\/script>/g),
    ].find((match) => attributes(match[1]).id === "guide-json-ld");
    assert.ok(script, `${pathname}: server-rendered guide structured data`);
    const data = JSON.parse(script[2]);
    const article = data["@graph"].find((item) => item["@type"] === "Article");
    const breadcrumb = data["@graph"].find(
      (item) => item["@type"] === "BreadcrumbList",
    );
    assert.equal(article.mainEntityOfPage["@id"], entry.url);
    assert.equal(
      article.headline,
      decode(html.match(/<h1\b[^>]*>([^<]*)<\/h1>/)[1]),
    );
    assert.equal(article.image[0], meta("og:image"));
    const visibleDate = tags(html, "time")[0].datetime;
    assert.equal(article.dateModified.slice(0, 10), visibleDate);
    assert.equal(Date.parse(article.dateModified), Date.parse(entry.lastmod));
    assert.deepEqual(
      breadcrumb.itemListElement.map((item) => item.item),
      [`${origin}${english ? "/en" : ""}/guide`, entry.url],
    );
    guideDates[locale].push(Date.parse(entry.lastmod));
    articles += 1;
  }
  console.log(`${pathname}: public metadata OK`);
}
assert.equal(articles, 6);
for (const locale of ["ko", "en"]) {
  const english = locale === "en";
  const path = english ? "/en/ai/connect" : "/ai/connect";
  const html = await (await request(path)).text();
  const head = html.split("</head>")[0];
  const links = tags(head, "link");
  const description = english
    ? "Connect your ottline timeline in read-only mode using the method that fits your AI app."
    : "사용하는 AI 환경에 맞는 방법으로 ottline 타임라인을 읽기 전용으로 연결할 수 있어요.";
  const metadata = tags(head, "meta");
  assert.equal(
    metadata.find((tag) => tag.name === "description")?.content,
    description,
  );
  assert.equal(
    metadata.find((tag) => tag.property === "og:description")?.content,
    description,
  );
  assert.ok(html.includes(`>${description}</p>`));
  assert.match(html, new RegExp(`<html[^>]*lang="${locale}"`));
  assert.equal(
    links.find((tag) => tag.rel === "canonical")?.href,
    origin + path,
  );
  assert.deepEqual(
    links
      .filter((tag) => tag.hreflang)
      .map((tag) => tag.href)
      .sort(),
    [
      `${origin}/ai/connect`,
      `${origin}/ai/connect`,
      `${origin}/en/ai/connect`,
    ].sort(),
  );
  const sections = html.match(/<section\b[^>]*>[\s\S]*?<\/section>/g) ?? [];
  const chatgpt = sections.find((section) =>
    section.includes('id="chatgpt-connection"'),
  );
  const mcp = sections.find((section) =>
    section.includes('id="mcp-connection"'),
  );
  assert.ok(chatgpt && mcp, `${path}: separate ChatGPT and MCP instructions`);
  assert.equal(
    tags(chatgpt, "a").find((tag) => tag.rel === "noreferrer")?.href,
    chatgptDirectory,
  );
  assert.match(
    chatgpt,
    english
      ? /ottline for ChatGPT.*what to watch or read next.*record connection code from My space or your saved recovery card on the ottline approval page.*read-only.*Notes, places, and occasions are off by default.*shared only if you select.*Include notes, places, and occasions/
      : /ChatGPT용 ottline.*다음 볼 작품이나 읽을 책.*복구 카드에서 확인한 기록 연결 코드를 ottline 승인 화면에 입력.*읽기 전용.*메모·장소·상황은 기본적으로 제외돼요.*메모·장소·상황도 포함하기.*선택한 경우에만 공유돼요/,
  );
  assert.doesNotMatch(chatgpt, previousChatgptCopy);
  assert.doesNotMatch(
    chatgpt,
    /<code\b|Claude|1\.1\.0|new timeline|새 타임라인|첫 기록으로/i,
  );
  assert.equal(
    new URL(decode(mcp.match(/<code[^>]*>([^<]+)<\/code>/)[1])).pathname,
    "/mcp",
  );
  assert.match(
    mcp,
    english
      ? /Connect with a remote MCP URL.*choose which timeline to connect and what it may read/
      : /원격 MCP 주소로 연결.*연결할 타임라인과 읽기를 허용할 범위를 고를 수 있어요/,
  );
  assert.doesNotMatch(
    mcp,
    /chatgpt|claude|record connection code|기록 연결 코드/i,
  );
  assert.ok(
    tags(html, "a").some(
      (tag) => tag.href === (english ? "/en/account" : "/account"),
    ),
  );
}

for (const locale of ["ko", "en"]) {
  const hubUrl = `${origin}${locale === "en" ? "/en" : ""}/guide`;
  assert.ok(
    Date.parse(entries.find((entry) => entry.url === hubUrl).lastmod) >=
      Math.max(...guideDates[locale]),
    `${locale}: guide hub follows its documents`,
  );
}

const privatePaths = [
  "/account",
  "/timeline",
  "/me/report",
  "/feedback",
  "/offline",
];
const privatePages = [
  ...privatePaths,
  ...privatePaths.map((path) => `/en${path}`),
  "/me/bookshelf",
];
for (const path of privatePages) {
  assert.ok(!entries.some((entry) => entry.url === `${origin}${path}`));
  const response = await request(path);
  const head = (await response.text()).split("</head>")[0];
  const robots = tags(head, "meta")
    .filter((tag) => ["robots", "googlebot"].includes(tag.name))
    .map((tag) => tag.content)
    .join(" ");
  assert.match(
    `${robots} ${response.headers.get("x-robots-tag") ?? ""}`,
    /noindex/i,
    `${path}: noindex`,
  );
  assert.ok(
    !tags(head, "link").some((tag) => tag.rel === "canonical" || tag.hreflang),
    `${path}: no public canonical or language alternates`,
  );
}
const privateRedirects = [
  ["/migration-helper", "/ko"],
  ["/en/migration-helper", "/en"],
  ["/en/me/bookshelf", "/en/timeline"],
];
for (const [path, destination] of privateRedirects) {
  assert.ok(!entries.some((entry) => entry.url === `${origin}${path}`));
  const response = await request(`${path}?qa=fixture`, 307);
  const location = response.headers.get("location");
  assert.ok(location, `${path}: redirect location`);
  assert.equal(new URL(location, base).href, new URL(destination, base).href);
}
const robots = await (await request("/robots.txt")).text();
assert.ok(robots.includes(`Sitemap: ${origin}/sitemap.xml`));
const llms = await (await request("/llms.txt")).text();
assert.match(llms, /^> ottline\(오티티라인\)은 /m);
assert.match(
  llms,
  /ChatGPT용 ottline과 원격 MCP 연결.*읽기 전용 조회·추천.*복구 카드.*기록 연결 코드.*메모·장소·상황은 기본 제외.*ottline 승인 화면/,
);
assert.match(llms, /read-only timeline lookup.*ottline for ChatGPT.*remote MCP.*recovery card.*ottline approval page.*off by default/);
const dataGuide = llms.split("## How data works")[1].split("## Main pages")[0];
assert.match(dataGuide, /메모·장소·상황은 기본 제외.*복사 전에 내 공간에서 직접 선택/);
assert.match(dataGuide, /Notes, places, and occasions are off by default.*in My space before copying/);
assert.match(dataGuide, /저장하는 것만으로는 외부에 전송되지 않습니다.*saving a share card image to your device alone does not send it/);
assert.match(
  llms,
  /\(https:\/\/ottline\.app\/ai\/connect\): ChatGPT용 ottline과 원격 MCP 연결 방법/,
);
assert.match(
  llms,
  /\(https:\/\/ottline\.app\/en\/ai\/connect\): ottline for ChatGPT and remote MCP setup/,
);
const mainLinks = llms.split("## Main pages")[1].split("## Product boundaries")[0];
assert.equal(Array.from(mainLinks.matchAll(/^- \[[^\]]+\]\(https:\/\/ottline\.app[^)]*\)/gm)).length, 12);
assert.match(mainLinks, /\[FAQ in English\]\(https:\/\/ottline\.app\/en\/faq\)/);
assert.doesNotMatch(llms, previousChatgptCopy);
assert.doesNotMatch(llms, /토스 인앱|Toss in-app|Claude/i);
console.log(
  `SEO runtime passed: ${entries.length} public URLs, ${privatePages.length} private pages, ${privateRedirects.length} private redirects, ${articles} articles, ${checkedImages.size} images.`,
);
