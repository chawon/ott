import { authorizationRequest } from "@/lib/ai/approvalContract";
import { approvalCopy } from "@/lib/ai/approvalCopy";
import {
  approvalConflict,
  approveBrowser,
  type BrowserApprovalOption,
  checkBrowserApproval,
  createApprovalBridge,
} from "@/lib/ai/browserApproval";

function enhanceApproval() {
  const codeForm = document.querySelector<HTMLFormElement>("#code-approval");
  const checkbox = document.querySelector<HTMLInputElement>("#include-context");
  const chooser = document.getElementById("context-choice");
  const browser = document.getElementById("browser-approval");
  const summary = document.getElementById("browser-summary");
  const button = document.querySelector<HTMLButtonElement>("#connect-browser");
  const warning = document.getElementById("browser-error");
  if (
    !codeForm ||
    !checkbox ||
    !chooser ||
    !browser ||
    !summary ||
    !button ||
    !warning
  )
    return;

  const parsed = authorizationRequest.safeParse(
    Object.fromEntries(new FormData(codeForm)),
  );
  if (!parsed.success) return;
  const authorization = parsed.data;
  const copy =
    approvalCopy[document.documentElement.lang === "ko" ? "ko" : "en"];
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
    for (const submit of submitButtons) submit.disabled = value;
  };

  const connect = async () => {
    if (busy || option.mode === "checking" || option.mode === "unavailable")
      return;
    setBusy(true);
    warning.hidden = true;
    summary.textContent = copy.working;
    try {
      const response = await approveBrowser({
        method: option.mode,
        option,
        authorization,
        bridge,
        includeContext: checkbox.checked,
        connected: (next) => {
          option = next;
        },
      });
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
