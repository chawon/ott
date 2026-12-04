import { type ChatGptLocale, getChatGptCopy } from "@/lib/chatgpt/copy";

type InputError = "codeRequired" | "invalidCode" | "invalidReviewer";

type ApprovalPage =
  | { params: URLSearchParams; clientName: string; reviewAvailable: boolean; error?: InputError }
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
  const title = escapeHtml("params" in page
    ? copy.title.replace("{app}", () => page.clientName.trim() || copy.unnamedClient)
    : copy.requestTitle);
  const error = page.error ? copy[page.error] : null;
  const errorText = error ? `<p id="input-error" class="approval-error" role="alert">${error}</p>` : "";
  const action = "/chatgpt/oauth/authorize";
  let content = `<p role="alert">${error}</p><p><a href="/chatgpt">${copy.helpLink}</a></p>`;

  if ("params" in page) {
    const hidden = Array.from(page.params, ([name, value]) => (
      `<input type="hidden" name="${escapeHtml(name)}" value="${escapeHtml(value)}">`
    )).join("");
    const reviewError = page.error === "invalidReviewer";
    const codeError = Boolean(page.error) && !reviewError;
    const reviewInvalid = reviewError ? ' aria-invalid="true" aria-describedby="input-error"' : "";
    const contextConsent = (helpId: string) => `
      <div>
        <label class="approval-context">
          <input type="checkbox" name="include_context" value="true" autocomplete="off" aria-describedby="${helpId}">
          ${copy.contextLabel}
        </label>
        <p id="${helpId}">${copy.contextHelp}</p>
      </div>`;

    content = `
      <form class="approval-form surface" action="${action}" method="post">
        ${hidden}
        <input type="hidden" name="login_method" value="code">
        <label for="pairing-code">${copy.codeLabel}
          <input id="pairing-code" name="pairing_code" type="password" autocomplete="off"
            autocapitalize="off" spellcheck="false" aria-describedby="code-help${codeError ? " input-error" : ""}"
            ${codeError ? 'aria-invalid="true" autofocus' : ""} required>
        </label>
        <p id="code-help">${copy.codeHint}</p>
        ${codeError ? errorText : ""}
        ${contextConsent("code-context-help")}
        <div class="approval-actions">
          <button class="button approval-confirm" type="submit" name="decision" value="approve">${copy.connect}</button>
          <button class="button" type="submit" name="decision" value="deny" formnovalidate>${copy.deny}</button>
        </div>
      </form>
      ${page.reviewAvailable ? `
        <details class="approval-review surface"${reviewError ? " open" : ""}>
          <summary>${copy.reviewLabel}</summary>
          <form class="approval-form" action="${action}" method="post">
            ${hidden}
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
            ${contextConsent("review-context-help")}
            <div class="approval-actions">
              <button class="button approval-confirm" type="submit" name="decision" value="approve">${copy.reviewConnect}</button>
            </div>
          </form>
        </details>` : ""}`;
  }

  return `<!doctype html>
<html lang="${locale}">
  <head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="color-scheme" content="light dark">
    <link rel="stylesheet" href="/chatgpt-v2.css">
    <title>${title} · ottline</title>
  </head>
  <body>
    <main class="approval-shell">
      <header class="approval-header surface">
        <p class="brand-label">ottline</p>
        <h1>${title}</h1>
        ${"params" in page ? `
          <p>${copy.lead}</p>
          <section class="approval-scope surface">
            <h2>${guidance.accessTitle}</h2>
            <ul>${guidance.accessItems.map((item) => `<li>${item}</li>`).join("")}</ul>
            <p>${guidance.cards.disconnectBody}</p>
          </section>` : ""}
      </header>
      ${content}
    </main>
  </body>
</html>`;
}
