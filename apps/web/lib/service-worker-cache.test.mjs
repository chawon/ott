import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import path from "node:path";
import test from "node:test";
import { fileURLToPath } from "node:url";
import vm from "node:vm";

const webRoot = path.resolve(
  path.dirname(fileURLToPath(import.meta.url)),
  "..",
);
const workerSource = readFileSync(
  path.join(webRoot, "public", "sw.js"),
  "utf8",
);
const layoutSource = readFileSync(
  path.join(webRoot, "app", "[locale]", "layout.tsx"),
  "utf8",
);

function createWorkerHarness({ cacheKeys = [], offline = false, stalled = false, cached = true } = {}) {
  const listeners = new Map();
  const deletedCacheKeys = [];
  const precacheRequests = [];
  const matchedPaths = [];
  const storedPaths = [];
  const fetchOptions = [];
  const pendingTimers = new Map();
  let nextTimer = 0;
  let fetchCount = 0;

  const context = {
    URL,
    Promise,
    Request,
    AbortController,
    setTimeout(callback, delay) {
      pendingTimers.set(++nextTimer, { callback, delay });
      return nextTimer;
    },
    clearTimeout(id) {
      pendingTimers.delete(id);
    },
    self: {
      location: { origin: "https://ottline.app" },
      addEventListener(type, listener) {
        listeners.set(type, listener);
      },
      skipWaiting() {},
      clients: { claim() {} },
    },
    importScripts(pathname) {
      assert.equal(pathname, "/offline/revision.js");
      context.self.ottlineOfflineRevision = "current";
    },
    caches: {
      async match() {
        return new Response("stale-cache-entry");
      },
      async open() {
        return {
          async addAll(requests) {
            precacheRequests.push(...requests);
          },
          async match(pathname) {
            matchedPaths.push(pathname);
            return cached ? new Response(`offline notice: ${pathname}`) : undefined;
          },
          async put(request) {
            storedPaths.push(new URL(request.url).pathname);
          },
        };
      },
      async keys() {
        return cacheKeys;
      },
      async delete(key) {
        deletedCacheKeys.push(key);
        return true;
      },
    },
    async fetch(_request, options) {
      fetchCount++;
      fetchOptions.push(options);
      if (offline) throw new TypeError("Network unavailable");
      if (stalled && options?.signal) {
        return new Promise((_, reject) => {
          options.signal.addEventListener("abort", () => reject(options.signal.reason), { once: true });
        });
      }
      return new Response("current-network-entry");
    },
  };

  vm.runInNewContext(workerSource, context, { filename: "sw.js" });
  return { listeners, deletedCacheKeys, precacheRequests, matchedPaths, storedPaths, fetchOptions, pendingTimers, get fetchCount() { return fetchCount; } };
}

function navigate(listeners, pathname) {
  let response;
  listeners.get("fetch")({
    request: {
      url: `https://ottline.app${pathname}`,
      method: "GET",
      mode: "navigate",
      headers: new Headers(),
      signal: new AbortController().signal,
    },
    respondWith(promise) {
      response = promise;
    },
  });
  return response;
}

test("precaches only public assets without cookies, redirects, or stale HTTP assets", async () => {
  const { listeners, precacheRequests } = createWorkerHarness();
  let installation;
  listeners.get("install")({
    waitUntil: (promise) => {
      installation = promise;
    },
  });
  await installation;

  const paths = precacheRequests.map(
    (request) => new URL(request.url).pathname,
  );
  for (const pathname of [
    "/offline/ko.html", "/offline/en.html",
    "/offline/account-ko.html", "/offline/account-en.html",
    "/offline/account-app.js", "/offline/account-app.css", "/offline/page.css",
  ]) {
    assert.ok(paths.includes(pathname), `${pathname} is available offline`);
  }
  assert.ok(paths.every((pathname) =>
    pathname.startsWith("/offline/") || pathname.startsWith("/brand/v2/") || pathname === "/favicon.ico",
  ));
  assert.ok(precacheRequests.every((request) =>
    request.cache === "reload" && request.credentials === "omit" && request.redirect === "error",
  ));
});

test("offline account and general navigations receive their localized documents", async () => {
  const { listeners, matchedPaths } = createWorkerHarness({ offline: true });
  for (const [pathname, document] of [
    ["/", "ko"],
    ["/timeline?sort=history", "ko"],
    ["/ko/timeline", "ko"],
    ["/en", "en"],
    ["/en/timeline", "en"],
    ["/enough", "ko"],
    ["/account", "account-ko"],
    ["/ko/account", "account-ko"],
    ["/account/?view=copy", "account-ko"],
    ["/en/account", "account-en"],
    ["/en/accounting", "en"],
  ]) {
    const response = await navigate(listeners, pathname);
    assert.equal(
      await response.text(),
      `offline notice: /offline/${document}.html`,
    );
    assert.equal(matchedPaths.at(-1), `/offline/${document}.html`);
  }
});

test("feedback navigations use the network and keep only the localized offline notice", async () => {
  for (const [pathname, locale] of [["/feedback", "ko"], ["/ko/feedback", "ko"], ["/en/feedback", "en"]]) {
    const online = createWorkerHarness();
    assert.equal(await (await navigate(online.listeners, pathname)).text(), "current-network-entry");
    assert.deepEqual(online.storedPaths, []);
    const offline = createWorkerHarness({ offline: true });
    assert.equal(await (await navigate(offline.listeners, pathname)).text(), `offline notice: /offline/${locale}.html`);
    assert.deepEqual(offline.matchedPaths, [`/offline/${locale}.html`]);
    assert.deepEqual(offline.storedPaths, []);
  }
});

test("successful account navigations return the network response without storing it", async () => {
  const { listeners, matchedPaths, storedPaths, pendingTimers } = createWorkerHarness();
  assert.equal(await (await navigate(listeners, "/en/account")).text(), "current-network-entry");
  assert.deepEqual(matchedPaths, []);
  assert.deepEqual(storedPaths, []);
  assert.equal(pendingTimers.size, 0);
});

test("ticket navigation bypasses HTTP and Cache Storage and uses only the generic offline page", async () => {
  const code = "A".repeat(43);
  for (const [prefix, locale] of [["", "ko"], ["/en", "en"]]) {
    const entry = `${prefix}/t/${code}`;
    for (const pathname of [entry, `${entry}/preview`]) {
      const online = createWorkerHarness();
      assert.equal(await (await navigate(online.listeners, pathname)).text(), "current-network-entry");
      assert.equal(online.fetchOptions[0].cache, "no-store");
      assert.deepEqual(online.matchedPaths, []);
      assert.deepEqual(online.storedPaths, []);
    }
    const stalled = createWorkerHarness({ stalled: true });
    const response = navigate(stalled.listeners, entry);
    const [timer] = stalled.pendingTimers.values();
    assert.equal(timer.delay, 6000);
    timer.callback();
    assert.equal(await (await response).text(), `offline notice: /offline/${locale}.html`);
    assert.equal(stalled.fetchCount, 1);
    assert.deepEqual(stalled.matchedPaths, [`/offline/${locale}.html`]);
  }
});

test("app start and direct account entry fall back when a connection stalls", async () => {
  const { listeners, pendingTimers } = createWorkerHarness({ stalled: true });
  for (const [url, offlineName] of [["/", "ko"], ["/en", "en"], ["/account", "account-ko"], ["/en/account", "account-en"]]) {
    const response = navigate(listeners, url);
    const [timer] = pendingTimers.values();
    assert.equal(timer.delay, 6000);
    timer.callback();
    assert.equal(await (await response).text(), `offline notice: /offline/${offlineName}.html`);
    assert.equal(pendingTimers.size, 0);
  }
  assert.equal(await (await navigate(listeners, "/ai/oauth/authorize")).text(), "current-network-entry");
  assert.equal(pendingTimers.size, 0);
});

test("waits for the network if the fallback document is missing", async () => {
  const worker = createWorkerHarness({ stalled: true, cached: false });
  const response = navigate(worker.listeners, "/account");
  const [timer] = worker.pendingTimers.values();
  timer.callback();
  assert.equal(await (await response).text(), "current-network-entry");
  assert.equal(worker.fetchCount, 2);
});

test("subresources are served from Cache Storage only when on the public allowlist", async () => {
  const { listeners, matchedPaths } = createWorkerHarness({ offline: true });
  let responsePromise;
  function read(pathname) {
    responsePromise = undefined;
    listeners.get("fetch")({
      request: new Request(`https://ottline.app${pathname}`),
      respondWith(promise) {
        responsePromise = promise;
      },
    });
    return responsePromise;
  }
  assert.equal(await (await read("/offline/account-app.js")).text(), "offline notice: /offline/account-app.js");
  for (const pathname of ["/api/logs", "/api/story-tickets/example", "/en/t/example/preview", "/chatgpt/oauth/authorize", "/en/account", "/offline/account-app.js?user=example"]) {
    assert.equal(read(pathname), undefined);
  }
  assert.deepEqual(matchedPaths, ["/offline/account-app.js"]);
});

test("bypasses persistent Cache Storage for Next RSC navigation data", () => {
  const { listeners } = createWorkerHarness();
  const request = new Request(
    "https://ottline.app/timeline?_rsc=current-build",
    {
      headers: {
        RSC: "1",
        "Next-Router-Prefetch": "1",
      },
    },
  );
  let responsePromise;

  listeners.get("fetch")({
    request,
    respondWith(promise) {
      responsePromise = promise;
    },
  });

  assert.equal(
    responsePromise,
    undefined,
    "the browser must fetch RSC data directly from the current deployment",
  );
});

test("bypasses the service worker for every admin request", () => {
  const { listeners } = createWorkerHarness();
  for (const pathname of [
    "/admin",
    "/admin?date=2026-12-27",
    "/admin/report?date=2026-12-27",
    "/admin/analytics?days=28&end=2026-12-28",
    "/admin/analytics",
    "/admin/api/feedback/threads",
    "/ko/admin/analytics",
    "/en/admin",
  ]) {
    const request = new Request(`https://ottline.app${pathname}`);
    let responsePromise;

    listeners.get("fetch")({
      request,
      respondWith(promise) {
        responsePromise = promise;
      },
    });

    assert.equal(
      responsePromise,
      undefined,
      `${pathname} must go directly to Cloudflare Access and the network`,
    );
  }
});

test("removes the previous ottline cache when the worker activates", async () => {
  const { listeners, deletedCacheKeys } = createWorkerHarness({
    cacheKeys: [
      "ottline-cache-v1",
      "ottline-cache-v2",
      "ottline-cache-v6",
      "ottline-cache-v7",
      "ottline-cache-v8",
      "ottline-cache-v8-previous",
      "ottline-cache-v8-current",
      "ott-pwa-v1",
      "unrelated-origin-cache",
    ],
  });
  let activationPromise;

  listeners.get("activate")({
    waitUntil(promise) {
      activationPromise = promise;
    },
  });
  await activationPromise;

  assert.deepEqual(deletedCacheKeys, [
    "ottline-cache-v1",
    "ottline-cache-v2",
    "ottline-cache-v6",
    "ottline-cache-v7",
    "ottline-cache-v8",
    "ottline-cache-v8-previous",
    "ott-pwa-v1",
  ]);
});

test("checks for the current worker even when hydration starts after load", () => {
  assert.match(layoutSource, /updateViaCache: "none"/);
  assert.match(layoutSource, /document\.readyState === "complete"/);
  assert.match(
    layoutSource,
    /window\.addEventListener\("load", registerServiceWorker, \{ once: true \}\)/,
  );
});
