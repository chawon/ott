"use client";

import { useSyncExternalStore } from "react";
import { getInstallBannerMode } from "./store-acquisition.mjs";
import { browserStoreSurface } from "./storeAcquisition";

interface BeforeInstallPromptEvent extends Event {
  userChoice: Promise<{ outcome: "accepted" | "dismissed" }>;
  prompt(): Promise<void>;
}

let installPrompt: BeforeInstallPromptEvent | null = null;
const listeners = new Set<() => void>();

function updatePrompt(next: BeforeInstallPromptEvent | null) {
  installPrompt = next;
  for (const listener of listeners) listener();
}

function capturePrompt(event: Event) {
  // Native-store devices keep the existing store offer.
  event.preventDefault();
  if (getInstallBannerMode(browserStoreSurface()) !== "browser-pwa") return;
  updatePrompt(event as BeforeInstallPromptEvent);
}

function clearPrompt() {
  updatePrompt(null);
}

function subscribe(listener: () => void) {
  if (listeners.size === 0) {
    window.addEventListener("beforeinstallprompt", capturePrompt);
    window.addEventListener("appinstalled", clearPrompt);
  }
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
    if (listeners.size === 0) {
      window.removeEventListener("beforeinstallprompt", capturePrompt);
      window.removeEventListener("appinstalled", clearPrompt);
    }
  };
}

export function useBrowserInstallPrompt() {
  return useSyncExternalStore(
    subscribe,
    () => installPrompt !== null,
    () => false,
  );
}

export async function requestBrowserInstall() {
  const prompt = installPrompt;
  if (!prompt) return;
  // Both install surfaces share Chrome's single-use event.
  clearPrompt();
  try {
    await prompt.prompt();
    await prompt.userChoice;
  } catch {
    // The browser may cancel before displaying the install dialog.
  }
}
