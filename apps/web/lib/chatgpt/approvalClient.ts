import { authorizationRequest } from "@/lib/ai/approvalContract";
import { approvalCopy } from "@/lib/ai/approvalCopy";
import { saveApprovalRecoveryCard } from "@/lib/ai/approvalRecoveryCard";
import {
  approvalConflict,
  approveBrowser,
  type BrowserApprovalOption,
  checkBrowserApproval,
  createApprovalBridge,
  prepareEmptyBrowser,
} from "@/lib/ai/browserApproval";

function enhanceApproval() {
  const codeForm = document.querySelector<HTMLFormElement>("#code-approval");
  const checkbox = document.querySelector<HTMLInputElement>("#include-context");
  const chooser = document.getElementById("context-choice");
  const browser = document.getElementById("browser-approval");
  const summary = document.getElementById("browser-summary");
  const button = document.querySelector<HTMLButtonElement>("#connect-browser");
  const warning = document.getElementById("browser-error");
  const recovery = document.getElementById("browser-recovery");
  const recoveryHeading = document.getElementById("recovery-heading");
  const recoveryLabel = document.getElementById("recovery-label");
  const recoveryCode = document.getElementById("recovery-code");
  const recoveryStatus = document.getElementById("recovery-status");
  const copyCode = document.querySelector<HTMLButtonElement>("#copy-recovery-code");
  const saveCard = document.querySelector<HTMLButtonElement>("#save-recovery-card");
  if (
    !codeForm ||
    !checkbox ||
    !chooser ||
    !browser ||
    !summary ||
    !button ||
    !warning ||
    !recovery ||
    !recoveryHeading ||
    !recoveryLabel ||
    !recoveryCode ||
    !recoveryStatus ||
    !copyCode ||
    !saveCard
  )
    return;

  const parsed = authorizationRequest.safeParse(
    Object.fromEntries(new FormData(codeForm)),
  );
  if (!parsed.success) return;
  const authorization = parsed.data;
  const locale = document.documentElement.lang === "ko" ? "ko" : "en";
  const copy = approvalCopy[locale];
  const bridge = createApprovalBridge(
    "/chatgpt/oauth/authorize/bridge",
    authorization,
  );
  const contextInputs = document.querySelectorAll<HTMLInputElement>(
    'input[name="include_context"]',
  );
  const submitButtons = document.querySelectorAll<HTMLButtonElement>(
    'button[type="submit"]',
  );
  let option: BrowserApprovalOption = { mode: "checking" };
  let busy = false;

  try {
    const theme = localStorage.getItem("theme-mode");
    if (theme === "light" || theme === "dark")
      document.documentElement.dataset.theme = theme;
  } catch {
    // The operating system's color scheme still applies.
  }

  const updateConsent = () => {
    for (const input of contextInputs) input.disabled = !checkbox.checked;
  };

  const setOption = (next: BrowserApprovalOption) => {
    option = next;
    recovery.hidden = next.mode !== "empty_ready";
    summary.hidden = next.mode === "empty_ready";
    if (next.mode === "empty_ready") {
      recoveryHeading.textContent = next.createdHere ? copy.emptyReadyTitle : copy.emptyReadyCodeLabel;
      recoveryLabel.hidden = !next.createdHere;
      recoveryCode.textContent = next.pairingCode;
    } else {
      recoveryCode.textContent = "";
    }
    button.hidden = next.mode === "checking" || next.mode === "unavailable";
    switch (next.mode) {
      case "checking":
        summary.textContent = copy.checking;
        break;
      case "unavailable":
        summary.textContent = copy.invalidDevice;
        break;
      case "browser":
        summary.textContent = copy.currentCount(next.count);
        button.textContent = copy.current;
        break;
      case "local_sync":
        summary.textContent = copy.localCount(next.count);
        button.textContent = copy.syncAndConnect;
        break;
      case "empty_ready":
        button.textContent = browser.dataset.finishLabel ?? copy.finishEmpty(copy.untitled);
        break;
      case "empty":
        summary.textContent = copy.startHelp;
        button.textContent = copy.begin;
        break;
    }
  };

  const showError = (message: string) => {
    warning.textContent = message;
    warning.hidden = false;
    warning.focus();
  };

  const setBusy = (value: boolean) => {
    busy = value;
    button.disabled = value;
    checkbox.disabled = value;
    copyCode.disabled = value;
    saveCard.disabled = value;
    for (const submit of submitButtons) submit.disabled = value;
  };

  const connect = async () => {
    if (busy || option.mode === "checking" || option.mode === "unavailable")
      return;
    setBusy(true);
    warning.hidden = true;
    summary.hidden = false;
    summary.textContent = copy.working;
    try {
      let response: Response;
      if (option.mode === "empty") {
        const started = await prepareEmptyBrowser(authorization, bridge);
        if (started.option) {
          setOption(started.option);
          recoveryHeading.focus();
          return;
        }
        response = started.response;
      } else {
        response = await approveBrowser({
          method: option.mode === "local_sync" ? "local_sync" : "browser",
          option,
          authorization,
          bridge,
          includeContext: checkbox.checked,
          connected: (next) => { option = next; },
        });
      }
      const result = await response.json();
      if (response.ok && typeof result.redirect === "string") {
        window.location.assign(result.redirect);
        return;
      }
      const message =
        response.status === 401
          ? copy.invalidDevice
          : response.status === 409
            ? copy.conflict
            : response.status === 400
              ? copy.invalidRequest
              : copy.unavailable;
      showError(message);
    } catch (error) {
      showError(approvalConflict(error) ? copy.conflict : copy.unavailable);
    } finally {
      setOption(option);
      setBusy(false);
    }
  };

  const keepCode = async (asCard: boolean) => {
    if (option.mode !== "empty_ready") return;
    recoveryStatus.hidden = true;
    const { pairingCode } = option;
    try {
      if (asCard) await saveApprovalRecoveryCard(pairingCode, locale);
      else await navigator.clipboard.writeText(pairingCode);
      recoveryStatus.textContent = asCard ? copy.savedRecoveryCard : copy.copiedCode;
    } catch {
      recoveryStatus.textContent = asCard ? copy.saveRecoveryCardFailed : copy.copyCodeFailed;
    }
    recoveryStatus.hidden = false;
  };

  copyCode.addEventListener("click", () => void keepCode(false));
  saveCard.addEventListener("click", () => void keepCode(true));
  checkbox.checked = false;
  updateConsent();
  checkbox.addEventListener("change", updateConsent);
  button.addEventListener("click", () => void connect());
  chooser.hidden = false;
  browser.hidden = false;
  setOption(option);
  void checkBrowserApproval(bridge)
    .then(setOption)
    .catch(() => setOption({ mode: "unavailable" }));
}

enhanceApproval();
