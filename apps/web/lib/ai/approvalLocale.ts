import { resolveChatGptLocale } from "../chatgpt/copy";

export const AI_APPROVAL_LOCALE_HEADER = "x-ottline-ai-approval-locale";

export function aiApprovalLocale(headers: Pick<Headers, "get">) {
  return resolveChatGptLocale(
    headers.get("accept-language"),
    headers.get(AI_APPROVAL_LOCALE_HEADER),
  );
}
