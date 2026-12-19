export type ChatGptLocale = "ko" | "en";

function supportedLocale(language: string): ChatGptLocale | undefined {
  const [tag] = language.trim().toLowerCase().split("-", 1);
  return tag === "ko" || tag === "en" ? tag : undefined;
}

export function resolveChatGptLocale(
  acceptLanguage?: string | null,
  uiLocales?: string | null,
): ChatGptLocale {
  for (const language of uiLocales?.split(/\s+/) ?? []) {
    const locale = supportedLocale(language);
    if (locale) return locale;
  }
  const preferred = (acceptLanguage?.split(",") ?? []).flatMap((entry) => {
    const [language, quality] = entry.split(";");
    const locale = supportedLocale(language);
    const weight = quality === undefined ? 1 : Number(quality.trim().replace(/^q=/i, ""));
    return locale && weight > 0 && weight <= 1 ? [{ locale, weight }] : [];
  });
  return preferred.sort((a, b) => b.weight - a.weight)[0]?.locale ?? "ko";
}

const sharedAccess = {
  ko: [
    "최근 기록의 작품명·연도·매체·표지, 상태·느낌·플랫폼·감상일을 읽어요.",
    "메모·장소·상황은 연결할 때 선택한 경우에만 읽어요.",
    "연결한 앱에서는 기록을 읽을 수 있어요. 새 기록은 ottline에서 남겨요.",
  ],
  en: [
    "The app can read the title, year, media type, cover, status, reaction, platform, and watch or reading date.",
    "Notes, places, and occasions are shared only if you opt in during connection.",
    "The connection is read-only. You keep new records in ottline.",
  ],
} as const;

const disconnectBody = {
  ko: "언제든 내 공간의 ‘연결된 기기’에서 연결을 끊을 수 있어요.",
  en: "Disconnect anytime under Connected devices in My space.",
} as const;

const chatGptCopy = {
  ko: {
    server: {
      resourceDescription: "ChatGPT 안에서 ottline 최근 기록을 보여줘요.",
      recentLogsTitle: "최근 기록 가져오기",
      recentLogsDescription:
        "사용자가 ottline에 동기화한 최근 영화·시리즈·책 기록을 읽어요. 매체, 상태, 플랫폼으로 걸러 볼 수 있고, 동의한 경우 장소와 상황도 조건으로 쓸 수 있어요.",
    },
    widget: {
      metaTitle: "ottline ChatGPT 위젯",
      hero: {
        eyebrow: "ottline for ChatGPT",
        title: "내 최근 기록",
        copy: "ottline에 동기화한 영화·시리즈·책 기록을 여기서 볼 수 있어요.",
      },
      status: {
        signedOut: "최근 기록을 불러오면 연결 화면이 열려요.",
        authRequired: "ottline을 연결한 뒤 최근 기록을 다시 불러오세요.",
        loading: "최근 기록을 불러오고 있어요.",
        loaded: "최근 기록을 불러왔어요.",
        unavailable: "최근 기록을 불러오지 못했어요. 잠시 후 다시 시도해 주세요.",
      },
      actions: {
        group: "최근 기록 조회",
        loadTimeline: "최근 기록 불러오기",
        loadMovies: "영화",
        loadSeries: "시리즈",
        loadBooks: "책",
      },
      timeline: {
        empty: "아직 보여 드릴 최근 기록이 없어요. ottline에 기록을 남긴 뒤 다시 열어 보세요.",
      },
      enums: {
        type: { movie: "영화", series: "시리즈", book: "책" },
        status: { DONE: "봤어요", IN_PROGRESS: "보는 중", WISHLIST: "보고 싶어요" },
        bookStatus: { DONE: "읽었어요", IN_PROGRESS: "읽는 중", WISHLIST: "읽고 싶어요" },
        rating: { 1: "아쉬워요", 3: "볼만해요", 5: "최고예요" },
        bookRating: { 1: "아쉬워요", 3: "무난해요", 5: "인생책" },
      },
    },
    page: {
      metaTitle: "ottline for ChatGPT",
      metaDescription: "ottline에 동기화한 최근 영화·시리즈·책 기록을 ChatGPT에서 확인하세요.",
      heroTitle: "최근 기록을 ChatGPT에서도 볼 수 있어요",
      heroDescription: "내 타임라인을 연결하면 ottline에 남긴 영화·시리즈·책 기록을 대화에서 불러올 수 있어요.",
      cards: {
        connectTitle: "연결하기",
        connectBody:
          "ChatGPT에서 최근 기록을 요청해 보세요. 연결 화면에서 이 브라우저의 타임라인을 연결하거나 새로 시작할 수 있어요. 다른 기기에서는 내 공간이나 복구 카드의 기록 연결 코드를 확인해 주세요.",
        firstRecordTitle: "첫 기록 남기기",
        firstRecordBody: "타임라인이 비어 있으면 ottline으로 돌아오는 링크를 보여 줘요. ottline에서 직접 첫 기록을 남긴 뒤 같은 연결에서 다시 물어보세요.",
        disconnectTitle: "연결 끊기",
        disconnectBody: disconnectBody.ko,
        mySpaceLink: "내 공간 열기",
      },
      accessTitle: "공유되는 기록",
      accessItems: sharedAccess.ko,
      reviewTitle: "이렇게 물어보세요",
      reviewBody: "“최근 읽은 책을 보여줘.” 또는 “최근 넷플릭스에서 본 영화를 보여줘.”",
      privacyLabel: "개인정보처리방침",
      supportLabel: "문의",
    },
    approval: {
      title: "내 타임라인을 ‘{app}’에 연결할까요?",
      requestTitle: "타임라인 연결 요청",
      unnamedClient: "이름 없는 앱",
      codeLabel: "기록 연결 코드",
      codeHint: "코드는 내 공간이나 보관해 둔 복구 카드에서 확인할 수 있어요.",
      deny: "지금은 안 할래요",
      reviewLabel: "앱 심사자 전용 로그인",
      reviewUser: "심사자 아이디",
      reviewPassword: "심사자 비밀번호",
      reviewConnect: "심사자 계정으로 연결하기",
      codeRequired: "기록 연결 코드를 입력해 주세요.",
      invalidCode: "코드를 확인하지 못했어요. 내 공간이나 복구 카드에서 다시 확인해 주세요.",
      invalidReviewer: "심사자 아이디와 비밀번호를 다시 확인해 주세요.",
      invalidRequest: "이 연결 요청을 확인할 수 없어요. 연결을 시작한 앱에서 최근 기록을 다시 요청해 주세요.",
      unavailable: "지금은 연결 화면을 열 수 없어요. 잠시 후 연결을 시작한 앱에서 다시 시도해 주세요.",
      helpLink: "연결 안내",
    },
    tools: {
      authRequired: "최근 기록을 보려면 ottline을 연결해 주세요.",
      recentLogsLoaded: "최근 기록을 불러왔어요.",
    },
  },
  en: {
    server: {
      resourceDescription: "Shows recent ottline records in ChatGPT.",
      recentLogsTitle: "List recent records",
      recentLogsDescription:
        "Read recent movie, series, and book records the user synced to ottline. Filter by media type, status, or platform, or by place and occasion with optional consent.",
    },
    widget: {
      metaTitle: "ottline ChatGPT widget",
      hero: {
        eyebrow: "ottline for ChatGPT",
        title: "My recent records",
        copy: "See the movies, series, and books you recently logged and synced to ottline.",
      },
      status: {
        signedOut: "Load your recent records to connect ottline.",
        authRequired: "Connect ottline and load your recent records again.",
        loading: "Loading your recent records…",
        loaded: "Recent records loaded.",
        unavailable: "Could not load recent records. Try again in a moment.",
      },
      actions: {
        group: "Recent records",
        loadTimeline: "Load recent records",
        loadMovies: "Movies",
        loadSeries: "Series",
        loadBooks: "Books",
      },
      timeline: {
        empty: "No recent records yet. Add a record in ottline and try again.",
      },
      enums: {
        type: { movie: "Movie", series: "Series", book: "Book" },
        status: { DONE: "Watched", IN_PROGRESS: "Watching", WISHLIST: "Want to watch" },
        bookStatus: { DONE: "Read", IN_PROGRESS: "Reading", WISHLIST: "Want to read" },
        rating: { 1: "Disappointing", 3: "Worth watching", 5: "Excellent" },
        bookRating: { 1: "Disappointing", 3: "Not bad", 5: "Life-changing" },
      },
    },
    page: {
      metaTitle: "ottline for ChatGPT",
      metaDescription: "See the movies, series, and books you recently logged in ottline, right in ChatGPT.",
      heroTitle: "See your recent records in ChatGPT",
      heroDescription: "Connect your ottline timeline to see what you watched and read recently right in the chat.",
      cards: {
        connectTitle: "Connect ottline",
        connectBody:
          "Ask ChatGPT for your recent records. On the approval page, connect a timeline from this browser or start a new one. To connect from another device, use the record connection code in My space or on your recovery card.",
        firstRecordTitle: "Leave your first record",
        firstRecordBody: "If your timeline is empty, follow the link back to ottline. Leave your first record there, then ask ChatGPT again using the same connection.",
        disconnectTitle: "Disconnect ottline",
        disconnectBody: disconnectBody.en,
        mySpaceLink: "Open My space",
      },
      accessTitle: "What you share",
      accessItems: sharedAccess.en,
      reviewTitle: "What to ask",
      reviewBody: "Try “Show me the books I read recently” or “Show me the movies I watched recently on Netflix.”",
      privacyLabel: "Privacy policy",
      supportLabel: "Support",
    },
    approval: {
      title: "Connect your timeline to {app}?",
      requestTitle: "Timeline connection request",
      unnamedClient: "an unnamed app",
      codeLabel: "Record connection code",
      codeHint: "Find the code in My space or on your saved recovery card.",
      deny: "Not now",
      reviewLabel: "Reviewer sign-in (app review only)",
      reviewUser: "Reviewer username",
      reviewPassword: "Reviewer password",
      reviewConnect: "Connect as a reviewer",
      codeRequired: "Enter your record connection code.",
      invalidCode: "We couldn’t confirm that code. Check the code in My space or on your recovery card.",
      invalidReviewer: "Check your reviewer username and password and try again.",
      invalidRequest: "We couldn’t open this connection request. Ask for your recent records again in the app where you started.",
      unavailable: "The approval page is temporarily unavailable. Try again in a moment from the app where you started.",
      helpLink: "Connection help",
    },
    tools: {
      authRequired: "Connect ottline to view your recent records.",
      recentLogsLoaded: "Loaded your recent records.",
    },
  },
} as const;

export function getChatGptCopy(locale: ChatGptLocale) {
  return chatGptCopy[locale];
}

export const chatGptWidgetI18n = {
  ko: chatGptCopy.ko.widget,
  en: chatGptCopy.en.widget,
} as const;
