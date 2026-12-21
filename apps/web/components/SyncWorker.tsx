"use client";

import { useEffect } from "react";
import { usePathname } from "@/i18n/routing";
import { currentAiFirstRecordScope } from "@/lib/ai/firstRecordScope";
import { trackPageOpenOnce } from "@/lib/analytics";
import { resumeLocalDeviceDisconnect, subscribeToDeviceChanges } from "@/lib/localStore";
import { syncOutbox } from "@/lib/sync";
import { flushCalendarEvents } from "@/lib/timelineCalendarEvents";

function isAdminPath(pathname: string) {
  return pathname === "/admin" || pathname.startsWith("/admin/");
}

function syncInBackground() {
  const scope = currentAiFirstRecordScope();
  if (scope && scope !== "composer") {
    // Complete an accepted unlink here without starting synchronization.
    void resumeLocalDeviceDisconnect().catch(() => {});
    return;
  }
  // Sync state exposes a retry without leaving a rejected background promise.
  void syncOutbox().catch(() => {});
}

export default function SyncWorker() {
  const pathname = usePathname();

  useEffect(() => {
    if (typeof window === "undefined") return;
    if (!("serviceWorker" in navigator)) return;
    if (!window.isSecureContext) return;

    if (process.env.NODE_ENV !== "production") {
      navigator.serviceWorker.getRegistrations().then((registrations) => {
        registrations.forEach((registration) => {
          void registration.unregister();
        });
      });
      if ("caches" in window) {
        caches.keys().then((keys) => {
          keys.forEach((key) => {
            if (key.startsWith("ott-pwa-")) {
              void caches.delete(key);
            }
          });
        });
      }
      return;
    }
  }, []);

  useEffect(() => {
    function handleVisible() {
      if (document.visibilityState === "visible") syncInBackground();
    }

    if (pathname) syncInBackground();
    const unsubscribe = subscribeToDeviceChanges(syncInBackground);
    window.addEventListener("online", syncInBackground);
    document.addEventListener("visibilitychange", handleVisible);

    return () => {
      unsubscribe();
      window.removeEventListener("online", syncInBackground);
      document.removeEventListener("visibilitychange", handleVisible);
    };
  }, [pathname]);

  useEffect(() => {
    if (!pathname || isAdminPath(pathname)) return;

    function trackCurrentPageOpen() {
      void trackPageOpenOnce(window.location.pathname);
      void flushCalendarEvents();
    }

    function handleOnline() {
      trackCurrentPageOpen();
    }

    function handleVisible() {
      if (document.visibilityState === "visible") trackCurrentPageOpen();
    }

    trackCurrentPageOpen();
    window.addEventListener("online", handleOnline);
    document.addEventListener("visibilitychange", handleVisible);

    return () => {
      window.removeEventListener("online", handleOnline);
      document.removeEventListener("visibilitychange", handleVisible);
    };
  }, [pathname]);

  return null;
}
