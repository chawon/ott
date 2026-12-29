import { getChatGptCopy } from "@/lib/chatgpt/copy";
import { Common as enCommon } from "@/messages/en.json";
import { Common as koCommon } from "@/messages/ko.json";

export const aiCopy = {
  ko: {
    title: "내 최근 기록",
    tool: "내 최근 타임라인 기록 조회",
    toolDescription: "동의한 범위에서 ottline의 최근 영화·시리즈·독서 기록을 읽어요.",
    start: "최근에 남긴 기록을 불러올 수 있어요.",
    load: "기록 불러오기",
    loading: "기록을 불러오고 있어요.",
    firstRecord: "첫 기록 남기러 가기",
    openFailed: "링크를 다시 눌러 브라우저에서 열어 주세요.",
    states: {
      loaded: "최근에 남긴 기록이에요.",
      empty_timeline: "아직 남긴 기록이 없어요. ottline에서 영화나 책을 하나 기록해 보세요.",
      no_matches: "이 조건에 맞는 기록이 없어요. 조건을 바꾸거나 지운 뒤 다시 조회해 보세요.",
      context_consent_required: "장소나 상황으로 찾으려면 추가 동의가 필요해요. 원하는 경우 ottline을 다시 연결하고 메모·장소·상황을 켜 주세요.",
      insufficient_scope: "기록을 읽을 권한이 없어요. ottline을 다시 연결하고 타임라인 읽기를 승인해 주세요.",
      invalid_token: "연결이 만료됐거나 해제됐어요. ottline을 다시 연결해 주세요.",
      unavailable: "기록을 불러오지 못했어요. 잠시 뒤 다시 시도해 주세요.",
    },
    enums: getChatGptCopy("ko").widget.enums,
    place: koCommon.placeLabels,
    occasion: koCommon.occasionLabels,
  },
  en: {
    title: "My recent records",
    tool: "Read recent timeline records",
    toolDescription: "Read recent movie, series, and book records within the access granted to ottline.",
    start: "Load the records you’ve left in ottline.",
    load: "Load records",
    loading: "Loading records…",
    firstRecord: "Leave your first record",
    openFailed: "Select the link again to open it in your browser.",
    states: {
      loaded: "Here are your recent records.",
      empty_timeline: "Your timeline is empty. Keep a movie, series, or book record in ottline.",
      no_matches: "No records match these filters. Change or clear the filters and try again.",
      context_consent_required: "Searching by place or occasion needs additional consent. To allow it, reconnect ottline and turn on ‘Include notes, places, and occasions’.",
      insufficient_scope: "Permission to read your records is missing. Reconnect ottline and allow timeline access.",
      invalid_token: "Your connection has expired or was removed. Reconnect ottline to continue.",
      unavailable: "Your records couldn’t be loaded. Try again in a moment.",
    },
    enums: getChatGptCopy("en").widget.enums,
    place: enCommon.placeLabels,
    occasion: enCommon.occasionLabels,
  },
};
