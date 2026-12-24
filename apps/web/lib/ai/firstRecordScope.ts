import type { BrowserIdentity } from "./approvalContract";

const codeLinkedDeviceKey = "watchlog.aiFirstRecordCodeDevice.v1";
const intendedDeviceKey = "watchlog.aiFirstRecordDevice.v1";

export function sameBrowserDevice(
  first: BrowserIdentity | undefined,
  second: BrowserIdentity | undefined,
) {
  return first?.userId === second?.userId && first?.deviceId === second?.deviceId;
}

export function aiFirstRecordScope(pathname: string, search: string) {
  const path = pathname.replace(/^\/(?:ko|en)(?=\/|$)/, "").replace(/\/$/, "");
  if (path === "/ai/first-record") return "return";
  const params = new URLSearchParams(search);
  if (params.get("ai_reconnect") !== "1") return;
  if (path === "/account") return "account";
  if (path === "/ai/connect") return "guide";
  if (path === "") return "composer";
}

export function currentAiFirstRecordScope() {
  if (typeof window === "undefined") return;
  return aiFirstRecordScope(window.location.pathname, window.location.search);
}

export function rememberFirstRecordDevice(identity: BrowserIdentity) {
  sessionStorage.setItem(intendedDeviceKey, JSON.stringify(identity));
}

export function isIntendedFirstRecordDevice(identity: BrowserIdentity) {
  return sessionStorage.getItem(intendedDeviceKey) === JSON.stringify(identity);
}

export function firstRecordTracking(search: { get: (name: string) => string | null }) {
  const params = new URLSearchParams();
  for (const [name, value] of [
    ["utm_source", "mcp_widget"],
    ["utm_medium", "ai_connector"],
    ["utm_campaign", "ai_first_record"],
  ]) {
    if (search.get(name) === value) params.set(name, value);
  }
  return params;
}

export function rememberCodeLinkedDevice(identity: BrowserIdentity) {
  sessionStorage.setItem(codeLinkedDeviceKey, JSON.stringify(identity));
}

export function isCodeLinkedDevice(identity: BrowserIdentity) {
  return sessionStorage.getItem(codeLinkedDeviceKey) === JSON.stringify(identity);
}

export function closeFirstRecordComposer(saved: boolean) {
  if (currentAiFirstRecordScope() !== "composer") return;
  const url = new URL(window.location.href);
  if (url.searchParams.get("quick") !== "1") return;
  if (saved) {
    url.searchParams.delete("quick");
    url.searchParams.delete("quick_focus");
    window.history.replaceState(window.history.state, "", url);
    return;
  }
  sessionStorage.removeItem(intendedDeviceKey);
  const prefix = url.pathname.startsWith("/en") ? "/en" : "";
  const params = firstRecordTracking(url.searchParams);
  return `${prefix}/ai/first-record${params.size ? `?${params}` : ""}`;
}
