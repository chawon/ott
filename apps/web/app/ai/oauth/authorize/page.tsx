import { headers } from "next/headers";

import { prepareAiApproval } from "@/lib/ai/approvalBackend";
import { authorizationRequest, preparedApproval } from "@/lib/ai/approvalContract";
import { approvalCopy } from "@/lib/ai/approvalCopy";
import { resolveChatGptLocale } from "@/lib/chatgpt/copy";

import ApprovalForm from "./ApprovalForm";

export default async function AuthorizeAiPage({
  searchParams,
}: {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const [query, requestHeaders] = await Promise.all([searchParams, headers()]);
  const locale = resolveChatGptLocale(requestHeaders.get("accept-language"),
    typeof query.ui_locales === "string" ? query.ui_locales : undefined);
  const copy = approvalCopy[locale];
  const authorization = authorizationRequest.safeParse(query);
  let error = copy.invalidRequest;
  if (authorization.success) {
    try {
      const response = await prepareAiApproval(authorization.data, undefined, requestHeaders.get("user-agent"));
      if (response.ok) {
        const prepared = preparedApproval.parse(await response.json());
        return <ApprovalForm locale={locale} authorization={authorization.data} clientName={prepared.clientName} />;
      }
      if (response.status !== 400) error = copy.unavailable;
    } catch {
      error = copy.unavailable;
    }
  }
  return <main className="approval-shell" lang={locale}>
    <section className="approval-header surface"><h1>ottline</h1><p role="alert">{error}</p></section>
  </main>;
}
