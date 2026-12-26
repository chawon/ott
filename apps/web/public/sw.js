importScripts("/offline/revision.js");

const CACHE_PREFIXES = ["ottline-cache-", "ott-pwa-"];
const CACHE_NAME = `ottline-cache-v8-${self.ottlineOfflineRevision}`;
const APP_ENTRY_TIMEOUT_MS = 6000;
const PRECACHE_URLS = [
  // Only public assets are stored. Record data remains in the app's IndexedDB.
  "/offline/ko.html",
  "/offline/en.html",
  "/offline/account-ko.html",
  "/offline/account-en.html",
  "/offline/account-app.js",
  "/offline/account-app.css",
  "/offline/page.css",
  "/brand/v2/app-icon-192.png",
  "/brand/v2/app-icon-512.png",
  "/brand/v2/app-icon-180.png",
  "/brand/v2/favicon.svg",
  "/favicon.ico",
];

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches
      .open(CACHE_NAME)
      .then((cache) =>
        cache.addAll(
          PRECACHE_URLS.map(
            (path) =>
              new Request(new URL(path, self.location.origin), {
                cache: "reload",
                credentials: "omit",
                redirect: "error",
              }),
          ),
        ),
      )
      .then(() => self.skipWaiting()),
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(
          keys
            .filter(
              (key) =>
                CACHE_PREFIXES.some((prefix) => key.startsWith(prefix)) &&
                key !== CACHE_NAME,
            )
            .map((key) => caches.delete(key)),
        ),
      )
      .then(() => self.clients.claim()),
  );
});

function isNextRscRequest(request, url) {
  return (
    url.searchParams.has("_rsc") ||
    request.headers.get("RSC") === "1" ||
    request.headers.has("Next-Router-State-Tree") ||
    request.headers.has("Next-Router-Prefetch")
  );
}

async function fetchNavigation(request, pathname) {
  const locale = /^\/en(?:\/|$)/.test(pathname) ? "en" : "ko";
  const isAccount = /^\/(?:(?:ko|en)\/)?account\/?$/.test(pathname);
  const isAppStart = /^\/(?:(?:ko|en)\/?)?$/.test(pathname);
  const isStoryTicket = /^\/(?:(?:ko|en)\/)?t(?:\/|$)/.test(pathname);
  const offlinePath = `/offline/${isAccount ? "account-" : ""}${locale}.html`;
  const controller =
    isAccount || isAppStart || isStoryTicket ? new AbortController() : null;
  const onAbort = () => controller?.abort(request.signal.reason);
  let timeout;

  if (controller) {
    if (request.signal.aborted) onAbort();
    else request.signal.addEventListener("abort", onAbort, { once: true });
    // An unreachable connection might stay pending instead of rejecting.
    timeout = setTimeout(() => controller.abort(), APP_ENTRY_TIMEOUT_MS);
  }
  try {
    const options = controller ? { signal: controller.signal } : undefined;
    return await fetch(request, isStoryTicket ? { ...options, cache: "no-store" } : options);
  } catch (error) {
    const cache = await caches.open(CACHE_NAME);
    const offlineDocument = await cache.match(offlinePath);
    if (offlineDocument) return offlineDocument;
    if (controller?.signal.aborted && !request.signal.aborted && !isStoryTicket) {
      return fetch(request);
    }
    throw error;
  } finally {
    if (controller) {
      clearTimeout(timeout);
      request.signal.removeEventListener("abort", onAbort);
    }
  }
}

self.addEventListener("fetch", (event) => {
  if (event.request.method !== "GET") {
    return;
  }

  const url = new URL(event.request.url);

  if (url.origin !== self.location.origin) {
    return;
  }

  // The explicit Korean inbox address sets the locale on its redirect.
  if (event.request.mode === "navigate" && /^\/ko\/feedback\/?$/.test(url.pathname)) {
    return;
  }

  if (
    /^\/(?:(?:ko|en)\/)?(?:admin|api|og)(?:\/|$)/.test(url.pathname) ||
    url.pathname.startsWith("/_next/") ||
    isNextRscRequest(event.request, url)
  ) {
    return;
  }

  if (event.request.mode === "navigate") {
    event.respondWith(fetchNavigation(event.request, url.pathname));
    return;
  }

  if (!url.search && PRECACHE_URLS.includes(url.pathname)) {
    event.respondWith(
      caches.open(CACHE_NAME).then(async (cache) =>
        (await cache.match(url.pathname)) ?? fetch(event.request),
      ),
    );
  }
});
