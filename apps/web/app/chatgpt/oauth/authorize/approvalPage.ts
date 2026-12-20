import { approvalCopy } from "@/lib/ai/approvalCopy";
import { type ChatGptLocale, getChatGptCopy } from "@/lib/chatgpt/copy";

type InputError = "codeRequired" | "invalidCode" | "invalidReviewer";
type ApprovalPage =
  | {
      params: URLSearchParams;
      clientName: string;
      reviewAvailable: boolean;
      error?: InputError;
    }
  | { error: "invalidRequest" | "unavailable" };

function escapeHtml(value: string) {
  return value
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;");
}

export function renderApprovalPage(locale: ChatGptLocale, page: ApprovalPage) {
  const { approval: copy, page: guidance } = getChatGptCopy(locale);
  const browser = approvalCopy[locale];
  const prepared = "params" in page;
  const title = escapeHtml(
    prepared
      ? copy.title.replace(
          "{app}",
          () => page.clientName.trim() || copy.unnamedClient,
        )
      : copy.requestTitle,
  );
  const error = page.error ? copy[page.error] : null;
  const errorText = error
    ? `<p id="input-error" class="approval-error" role="alert">${error}</p>`
    : "";
  const action = "/chatgpt/oauth/authorize";
  let content = `<section class="approval-header surface">${errorText}<p><a href="/chatgpt">${copy.helpLink}</a></p></section>`;

  if (prepared) {
    const hidden = Array.from(
      page.params,
      ([name, value]) =>
        `<input type="hidden" name="${escapeHtml(name)}" value="${escapeHtml(value)}">`,
    ).join("");
    const contextInput =
      '<input type="hidden" name="include_context" value="true" disabled>';
    const reviewError = page.error === "invalidReviewer";
    const codeError = Boolean(page.error) && !reviewError;
    const reviewInvalid = reviewError
      ? ' aria-invalid="true" aria-describedby="input-error"'
      : "";

    content = `
      <section class="approval-scope surface" aria-labelledby="approval-access">
        <h2 id="approval-access">${guidance.accessTitle}</h2>
        <ul>${guidance.accessItems.map((item) => `<li>${item}</li>`).join("")}</ul>
        <label class="approval-consent" id="context-choice" hidden>
          <input id="include-context" type="checkbox" autocomplete="off">
          ${browser.context}
        </label>
        <p>${guidance.cards.disconnectBody}</p>
      </section>

      <div class="approval-options surface">
        <section class="approval-browser" id="browser-approval" data-finish-label="${escapeHtml(browser.finishEmpty(page.clientName.trim() || browser.untitled))}" hidden>
          <p id="browser-summary" role="status"></p>
          <div class="approval-recovery" id="browser-recovery" hidden>
            <h2 id="recovery-heading" tabindex="-1"></h2>
            <p id="recovery-label" hidden>${browser.emptyReadyCodeLabel}</p>
            <code class="approval-recovery-code" id="recovery-code" data-clarity-mask="true"></code>
            <p>${browser.emptyReadyHelp}</p>
            <div class="approval-recovery-actions">
              <button class="button" type="button" id="copy-recovery-code">${browser.copyCode}</button>
              <button class="button" type="button" id="save-recovery-card">${browser.saveRecoveryCard}</button>
            </div>
            <p id="recovery-status" role="status" hidden></p>
          </div>
          <button class="button" type="button" id="connect-browser" hidden></button>
          <p class="approval-error" id="browser-error" role="alert" tabindex="-1" hidden></p>
        </section>

        <details class="approval-review"${codeError ? " open" : ""}>
          <summary>${browser.codeOption}</summary>
          <form id="code-approval" class="approval-form" action="${action}" method="post">
            ${hidden}
            ${contextInput}
            <input type="hidden" name="login_method" value="code">
            <label for="pairing-code">${copy.codeLabel}
              <input id="pairing-code" name="pairing_code" type="password" autocomplete="off"
                autocapitalize="off" spellcheck="false" aria-describedby="code-help${codeError ? " input-error" : ""}"
                ${codeError ? 'aria-invalid="true" autofocus' : ""} required>
            </label>
            <p id="code-help">${copy.codeHint}</p>
            ${codeError ? errorText : ""}
            <button class="button" type="submit" name="decision" value="approve">${browser.codeAction}</button>
          </form>
        </details>

        <form action="${action}" method="post">
          ${hidden}
          <button class="button" type="submit" name="decision" value="deny">${copy.deny}</button>
        </form>
      </div>
      ${
        page.reviewAvailable
          ? `
        <details class="approval-review surface"${reviewError ? " open" : ""}>
          <summary>${copy.reviewLabel}</summary>
          <form class="approval-form" action="${action}" method="post">
            ${hidden}
            ${contextInput}
            <input type="hidden" name="login_method" value="review">
            <label for="review-username">${copy.reviewUser}
              <input id="review-username" name="review_username" autocomplete="username"
                autocapitalize="off" spellcheck="false"${reviewInvalid}${reviewError ? " autofocus" : ""} required>
            </label>
            <label for="review-password">${copy.reviewPassword}
              <input id="review-password" name="review_password" type="password"
                autocomplete="current-password"${reviewInvalid} required>
            </label>
            ${reviewError ? errorText : ""}
            <button class="button" type="submit" name="decision" value="approve">${copy.reviewConnect}</button>
          </form>
        </details>`
          : ""
      }`;
  }

  return `<!doctype html>
<html lang="${locale}">
  <head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="color-scheme" content="light dark">
    <link rel="stylesheet" href="/chatgpt-v2.css">
    ${prepared ? '<script type="module" src="/chatgpt-approval.js"></script>' : ""}
    <title>${title} · ottline</title>
  </head>
  <body>
    <main class="approval-shell">
      <header class="approval-header surface">
        <p class="brand-label">ottline</p>
        <h1>${title}</h1>
      </header>
      ${content}
    </main>
  </body>
</html>`;
}
