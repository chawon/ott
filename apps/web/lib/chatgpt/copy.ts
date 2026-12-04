export type ChatGptLocale = "ko" | "en";

export function resolveChatGptLocale(value?: string | null): ChatGptLocale {
  for (const language of value?.toLowerCase().split(",") ?? []) {
    const [tag] = language.trim().split(/[;-]/, 1);
    if (tag === "ko" || tag === "en") return tag;
  }
  return "ko";
}

const chatGptCopy = {
  ko: {
    server: {
      resourceDescription: "ChatGPT 안에서 ottline 최근 기록을 보여줘요.",
      recentLogsTitle: "최근 기록 가져오기",
      recentLogsDescription:
        "사용자가 ottline에 동기화한 최근 영화·시리즈·책 기록을 조회합니다. 매체, 상태, 플랫폼으로 걸러 볼 수 있습니다.",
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
        loaded: "최근 기록을 불러왔어요.",
        unavailable: "최근 기록을 불러오지 못했어요. 잠시 후 다시 시도해 주세요.",
      },
      actions: {
        loadTimeline: "최근 기록 불러오기",
        loadMovies: "영화",
        loadSeries: "시리즈",
        loadBooks: "책",
      },
      timeline: {
        empty: "표시할 최근 기록이 없어요.",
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
      heroEyebrow: "ChatGPT App",
      heroTitle: "ottline 기록을 ChatGPT에서 보세요",
      heroDescription: "ottline에 동기화한 영화·시리즈·책의 최근 기록을 대화에서 확인할 수 있어요.",
      cards: {
        connectTitle: "연결하기",
        connectBody:
          "ChatGPT에서 최근 기록을 요청하고 ottline 승인 화면을 여세요. 내 공간이나 복구 카드에서 확인한 기록 연결 코드를 입력하세요.",
        timelineTitle: "최근 기록 보기",
        timelineBody:
          "최근 영화·시리즈·책 기록을 불러와요. 매체, 상태, 플랫폼으로 걸러 볼 수 있어요.",
        disconnectTitle: "연결 끊기",
        disconnectBody: "내 공간의 ‘연결된 기기’에서 ChatGPT 연결을 해제하세요.",
      },
      accessTitle: "공유되는 기록",
      accessItems: [
        "ChatGPT가 읽는 항목은 작품명·연도·매체·표지, 상태·느낌·플랫폼·감상일이에요.",
        "메모·장소·상황은 ottline에 남아요.",
        "연결은 읽기 전용이에요.",
      ],
      reviewTitle: "이렇게 물어보세요",
      reviewBody: "“최근 읽은 책을 보여줘.” 또는 “최근 넷플릭스에서 본 영화를 보여줘.”",
      privacyLabel: "개인정보처리방침",
      supportLabel: "문의",
    },
    tools: {
      authRequired: "최근 기록을 보려면 ottline을 연결해 주세요.",
      recentLogsLoaded: "최근 기록을 불러왔어요.",
      recentLogsEmpty: "표시할 최근 기록이 없어요.",
      recentLogsUnavailable: "최근 기록을 불러오지 못했어요. 잠시 후 다시 시도해 주세요.",
    },
  },
  en: {
    server: {
      resourceDescription: "Shows recent ottline records in ChatGPT.",
      recentLogsTitle: "List recent records",
      recentLogsDescription:
        "Retrieve recent movie, series, and book records the user synced to ottline. Filter by media type, status, or platform.",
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
        loaded: "Recent records loaded.",
        unavailable: "Could not load recent records. Try again in a moment.",
      },
      actions: {
        loadTimeline: "Load recent records",
        loadMovies: "Movies",
        loadSeries: "Series",
        loadBooks: "Books",
      },
      timeline: {
        empty: "No recent records to show.",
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
      heroEyebrow: "ChatGPT App",
      heroTitle: "See your ottline records in ChatGPT",
      heroDescription: "See recent movie, series, and book records you synced to ottline during a ChatGPT conversation.",
      cards: {
        connectTitle: "Connect ottline",
        connectBody:
          "Ask ChatGPT for your recent records to open the ottline approval page. Enter the record connection code from My space or your recovery card.",
        timelineTitle: "View recent records",
        timelineBody:
          "Load recent movie, series, and book records. Filter by media type, status, or platform.",
        disconnectTitle: "Disconnect ottline",
        disconnectBody: "Open Connected devices in My space and remove the ChatGPT connection.",
      },
      accessTitle: "What you share",
      accessItems: [
        "ChatGPT can read the title, year, media type, cover, status, reaction, platform, and watch or reading date.",
        "Notes, places, and occasions stay in ottline.",
        "The connection is read-only.",
      ],
      reviewTitle: "What to ask",
      reviewBody: "“Show me the books I read recently.” or “Show me the movies I watched recently on Netflix.”",
      privacyLabel: "Privacy policy",
      supportLabel: "Support",
    },
    tools: {
      authRequired: "Connect ottline to view your recent records.",
      recentLogsLoaded: "Loaded your recent records.",
      recentLogsEmpty: "No recent records found.",
      recentLogsUnavailable: "Could not load recent records. Try again in a moment.",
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
