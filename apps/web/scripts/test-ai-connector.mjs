import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { randomUUID } from "node:crypto";
import { once } from "node:events";
import { createServer } from "node:http";
import { setTimeout as delay } from "node:timers/promises";
import { chromium } from "playwright";

// Web and Chromium run normally. Only the API and connector callback are fixtures.
const webRoot = new URL("../", import.meta.url);
const backend = `http://127.0.0.1:${process.env.AI_TEST_BACKEND_PORT ?? 8080}`;
const origin = `http://127.0.0.1:${process.env.AI_TEST_WEB_PORT ?? 3357}`;
const resource = origin + "/mcp";
const issuer = origin + "/ai/oauth";
const callback = "https://connector-fixture.invalid/return";
const connectionCode = "OTTTEST2";
const title = {
  id: "10000000-0000-4000-8000-000000000099", type: "movie", name: "A fixture film",
  provider: "TMDB", providerId: "27205", year: 2010, posterUrl: null,
};
const book = {
  type: "book", name: "A fixture book", year: 2025,
  posterUrl: "https://books.google.com/books/content?id=book-fixture&token=private-marker",
};
const newAccount = () => ({ userId: randomUUID(), deviceId: randomUUID(), pairingCode: connectionCode });
const existing = newAccount();
const otherBrowser = newAccount();
const owners = new Map([[existing.userId, existing], [otherBrowser.userId, otherBrowser]]);
const records = new Map([[existing.userId, [{ title: book, status: "DONE", note: "Fixture note", place: "HOME", occasion: "ALONE" }]]]);
const codes = new Map();
const tokens = new Map();
const onboarded = new Map();
const snapshots = [];
let loseFirstReply = true;
let decisionCount = 0;
let rpcId = 0;

const server = createServer(async (request, response) => {
  const url = new URL(request.url, backend);
  const identity = owners.get(request.headers["x-user-id"]);
  const active = identity?.deviceId === request.headers["x-device-id"] ? identity : undefined;
  const json = (status, body) => response.writeHead(status, { "content-type": "application/json" }).end(JSON.stringify(body));
  async function body() {
    const chunks = [];
    for await (const chunk of request) chunks.push(chunk);
    return Buffer.concat(chunks).toString();
  }
  function check(params) {
    return params.get("client_id") === "fixture-client" && params.get("redirect_uri") === callback &&
      params.get("resource") === resource && params.get("code_challenge_method") === "S256";
  }
  if (url.pathname === "/oauth/ai/.well-known/oauth-authorization-server") {
    return json(200, {
      issuer, authorization_endpoint: issuer + "/authorize", token_endpoint: issuer + "/token",
      registration_endpoint: issuer + "/register", grant_types_supported: ["authorization_code", "refresh_token"],
      code_challenge_methods_supported: ["S256"],
    });
  }
  if (url.pathname === "/oauth/ai/authorize/prepare") {
    if (!check(url.searchParams)) return json(400, { error: "invalid_request" });
    if (request.headers["x-user-id"] && !active) return json(401, { error: "invalid_device" });
    return json(200, { clientName: "Fixture AI", scopes: ["timeline.read"],
      browser: active ? { status: "active", recordCount: records.get(active.userId)?.length ?? 0 } : { status: "unavailable" },
    });
  }
  if (url.pathname === "/oauth/ai/onboarding") {
    const input = JSON.parse(await body());
    if (!check(new URLSearchParams(input.authorization))) return json(400, { error: "invalid_request" });
    const key = request.headers["idempotency-key"];
    if (!/^[a-z\d_-]{43}$/i.test(key ?? "")) return json(400, { error: "invalid_request" });
    const saved = onboarded.get(key);
    if (saved && saved.request !== JSON.stringify(input)) return json(409, { error: "onboarding_conflict" });
    if (saved) return json(200, saved.identity);
    const account = newAccount();
    owners.set(account.userId, account);
    onboarded.set(key, { identity: account, request: JSON.stringify(input) });
    snapshots.push(input);
    if (input.mode === "local_sync") records.set(account.userId, input.snapshot.logs.map((log) => ({ id: log.id, status: log.payload.status, titleId: log.payload.titleId })));
    if (loseFirstReply) {
      loseFirstReply = false;
      return json(503, { error: "unavailable" });
    }
    return json(200, account);
  }
  if (url.pathname === "/oauth/ai/authorize/decision") {
    const params = new URLSearchParams(await body());
    if (!check(params)) return json(400, { error: "invalid_request" });
    const target = new URL(callback);
    target.searchParams.set("state", params.get("state"));
    ++decisionCount;
    if (params.get("decision") === "deny") target.searchParams.set("error", "access_denied");
    else {
      const account = params.get("login_method") === "browser" ? active :
        params.get("pairing_code") === connectionCode ? existing : undefined;
      if (!account) return json(400, { error: "invalid_request", reason: "invalid_pairing_code", field: "pairing_code" });
      const code = randomUUID();
      codes.set(code, { userId: account.userId, context: params.get("include_context") === "true" });
      target.searchParams.set("code", code);
    }
    return response.writeHead(303, { location: target.href }).end();
  }
  if (url.pathname === "/oauth/ai/token") {
    const form = new URLSearchParams(await body());
    const approval = codes.get(form.get("code"));
    if (!approval || form.get("redirect_uri") !== callback) return json(400, { error: "invalid_grant" });
    const token = randomUUID();
    tokens.set(token, approval);
    codes.delete(form.get("code"));
    return json(200, { access_token: token, scope: "timeline.read", refresh_token: "fixture-refresh" });
  }
  if (url.pathname === "/api/ai/timeline/logs") {
    const approval = tokens.get(request.headers.authorization?.replace(/^Bearer /, ""));
    if (!approval) return json(401, { error: "invalid_token" });
    if (approval.scope === "none") return json(403, { error: "insufficient_scope" });
    const params = url.searchParams;
    if (!approval.context && (params.has("place") || params.has("occasion"))) return json(403, { error: "context_consent_required" });
    const all = records.get(approval.userId) ?? [];
    const queries = ["titleType", "ott", "status", "place", "occasion"];
    const matches = all.filter((item) => (!params.has("titleType") || params.get("titleType") === (item.title ?? title).type) &&
      queries.slice(1).every((field) => !params.has(field) || params.get(field) === item[field]));
    return json(200, {
      items: matches.map((log) => ({
        title: { ...(log.title ?? title), id: undefined }, status: log.status, rating: null, ott: null,
        watchedAt: (log.watchedAt ?? "2026-12-06").slice(0, 10),
        ...(approval.context ? { note: log.note, place: log.place, occasion: log.occasion } : {}),
      })),
      emptyReason: matches.length ? null : queries.some((key) => params.has(key)) ? "no_matches" : "empty_timeline",
    });
  }
  if (url.pathname === "/api/auth/devices") return active ? json(200, [{ id: active.deviceId }]) : json(401, {});
  if (url.pathname === "/api/titles/search") return json(200, [title]);
  if (url.pathname === "/api/sync/push") {
    const input = JSON.parse(await body());
    if (!active || input.userId !== active.userId || input.deviceId !== active.deviceId) return json(401, {});
    const changes = input.changes.logs;
    records.set(active.userId, changes.map((entry) => ({ id: entry.id, ...entry.payload, createdAt: entry.updatedAt, updatedAt: entry.updatedAt })));
    return json(200, { accepted: changes.map((entry) => entry.id), rejected: [] });
  }
  if (url.pathname === "/api/sync/pull") {
    return json(200, { serverTime: new Date().toISOString(), changes: { logs: [], titles: [] } });
  }
  if (url.pathname.startsWith("/api/tmdb/")) return json(200, { genres: [], directors: [], cast: [] });
  if (url.pathname.startsWith("/api/titles/") || url.pathname.startsWith("/api/discussions") || url.pathname === "/api/logs") return json(200, []);
  return json(200, {});
});

function authorizeUrl(locale, state = "fixture-state") {
  return issuer + "/authorize?" + new URLSearchParams({
    client_id: "fixture-client", redirect_uri: callback, response_type: "code", code_challenge_method: "S256",
    code_challenge: "a".repeat(43), resource, state, ui_locales: locale,
  });
}

async function until(work) {
  for (let attempt = 0; attempt < 100; attempt++) {
    const value = await work();
    if (value) return value;
    await delay(100);
  }
  throw new Error("Timed out awaiting fixture state");
}

async function rpc(token, lang, method, params) {
  const response = await fetch(resource, {
    method: "POST",
    headers: { authorization: `Bearer ${token}`, "accept-language": lang, accept: "application/json, text/event-stream", "content-type": "application/json" },
    body: JSON.stringify({ jsonrpc: "2.0", id: ++rpcId, method, params }),
  });
  assert.equal(response.status, 200);
  const message = await response.json();
  assert.ok(message.result, JSON.stringify(message));
  return message.result;
}

const readTimeline = (token, lang, args = {}) => rpc(token, lang, "tools/call", {
  name: "timeline.list_recent_logs", arguments: args,
});

async function exchange(page, state = "fixture-state") {
  await page.waitForURL(`${callback}**`);
  const target = new URL(page.url());
  assert.equal(target.searchParams.get("state"), state);
  const response = await fetch(issuer + "/token", {
    method: "POST",
    body: new URLSearchParams({ grant_type: "authorization_code", code: target.searchParams.get("code"), redirect_uri: callback }),
  });
  assert.equal(response.status, 200);
  return (await response.json()).access_token;
}

async function browserProfile(browser, lang) {
  const context = await browser.newContext({
    locale: lang, viewport: lang === "ko" ? { width: 390, height: 760 } : { width: 1280, height: 850 },
    colorScheme: lang === "ko" ? "dark" : "light", serviceWorkers: "block",
  });
  await context.route("**/*", (route) => {
    if (route.request().url().startsWith(callback)) return route.fulfill({ contentType: "text/html", body: "<title>Fixture callback</title>" });
    if (new URL(route.request().url()).origin === origin) return route.continue();
    return route.abort();
  });
  return context;
}

async function checkApprovalLanguage() {
  const cases = [
    { ui: ["fr en-GB ko"], accept: "ko-KR", expected: "en", valid: true,
      copy: "Connect your timeline to Fixture AI?" },
    { ui: ["ko-KR en"], accept: "en-US", expected: "ko", valid: true,
      copy: "내 타임라인을 ‘Fixture AI’에 연결할까요?" },
    { ui: [], accept: "en-US", expected: "en", valid: false,
      copy: "We couldn’t confirm the connection request" },
    { ui: ["fr", "en"], accept: "ko-KR", expected: "ko", valid: false,
      copy: "연결 요청을 확인하지 못했어요" },
  ];
  for (const { ui, accept, expected, valid, copy } of cases) {
    const url = new URL(valid ? authorizeUrl(expected) : issuer + "/authorize");
    url.searchParams.delete("ui_locales");
    for (const hint of ui) url.searchParams.append("ui_locales", hint);
    const response = await fetch(url, { headers: { "accept-language": accept } });
    assert.equal(response.status, 200);
    const html = await response.text();
    assert.match(html, new RegExp(`<html[^>]*lang="${expected}"`));
    assert.ok(html.includes(copy), `Expected server-rendered ${expected} approval copy`);
  }
  console.log("PASS approval document and copy agree for Korean, English and invalid requests");
}

async function mountWidget(page, lang, html) {
  await page.evaluate(({ lang, html }) => {
    const iframe = document.createElement("iframe");
    window.addEventListener("message", (event) => {
      if (event.source !== iframe.contentWindow || event.data?.jsonrpc !== "2.0") return;
      const { id, method, params } = event.data;
      if (method === "ui/initialize") {
        iframe.contentWindow.postMessage({
          jsonrpc: "2.0", id, result: {
            protocolVersion: "2026-01-26", hostInfo: { name: "fixture", version: "1.0.0" },
            hostCapabilities: { openLinks: {} }, hostContext: { locale: lang },
          },
        }, "*");
      }
      if (method === "ui/notifications/initialized") document.body.dataset.widgetReady = "true";
      if (method === "ui/open-link") {
        document.body.dataset.widgetOpened = params.url;
        iframe.contentWindow.postMessage({ jsonrpc: "2.0", id, result: {} }, "*");
      }
    });
    iframe.srcdoc = html;
    document.body.append(iframe);
  }, { lang, html });
  await page.locator('body[data-widget-ready="true"]').waitFor();
  return page.frameLocator("iframe");
}

function renderWidgetResult(page, result) {
  return page.evaluate((value) => document.querySelector("iframe").contentWindow.postMessage({
    jsonrpc: "2.0", method: "ui/notifications/tool-result", params: value,
  }, "*"), result);
}

async function driveFirstRecord(browser, lang) {
  const context = await browserProfile(browser, lang);
  const page = await context.newPage();
  try {
    await page.goto(authorizeUrl(lang));
    assert.equal(await page.locator("html").getAttribute("lang"), lang);
    const consent = page.getByRole("checkbox");
    assert.equal(await consent.isChecked(), false);
    const begin = page.getByRole("button", { name: lang === "ko" ? "새 타임라인 만들고 바로 연결하기" : "Start a new timeline and connect" });
    await begin.press("Enter");
    if (lang === "ko") {
      await page.getByText(/같은 선택으로 다시 시도/).waitFor();
      const initial = onboarded.size;
      await begin.press("Enter");
      await page.waitForURL(`${callback}**`);
      assert.equal(onboarded.size, initial, "retry reuses the same onboarding session");
    }
    const token = await exchange(page);
    const empty = await readTimeline(token, lang, { sort: "history" });
    const filtered = await readTimeline(token, lang, { type: "book" });
    const refused = await readTimeline(token, lang, { place: "HOME" });
    tokens.set("fixture-limited", { userId: existing.userId, scope: "none" });
    const denied = await readTimeline("fixture-limited", lang);
    const revoked = await readTimeline("fixture-revoked", lang);
    assert.deepEqual([empty, filtered, refused, denied, revoked].map((result) => result.structuredContent.state),
      ["empty_timeline", "no_matches", "context_consent_required", "insufficient_scope", "invalid_token"]);
    const returnUrl = empty.structuredContent.firstRecordUrl;
    assert.ok(empty.content[0].text.includes(returnUrl));
    assert.equal(new URL(returnUrl).searchParams.get("utm_source"), "mcp_widget");
    for (const result of [filtered, refused, denied, revoked]) assert.equal(result.structuredContent.firstRecordUrl, undefined);
    for (const result of [refused, denied, revoked]) assert.equal(result.isError, true);
    const widget = await rpc(token, lang, "resources/read", { uri: "ui://ottline/ai-timeline.html" });
    const frame = await mountWidget(page, lang, widget.contents[0].text);
    for (const result of [empty, filtered, refused, denied, revoked]) {
      await renderWidgetResult(page, result);
      await frame.getByText(result.content[0].text.split("\n")[0], { exact: true }).waitFor();
      assert.equal(await frame.locator("#first-record").isVisible(), result === empty);
      if (result === empty) {
        await frame.locator("#first-record").press("Enter");
        const body = page.locator("body");
        await until(() => body.getAttribute("data-widget-opened"));
        assert.equal(await body.getAttribute("data-widget-opened"), returnUrl);
      }
    }
    await page.goto(returnUrl);
    const choose = page.getByRole("button", { name: lang === "ko" ? "작품 골라 기록하기" : "Choose a title to log" });
    await choose.press("Enter");
    await page.getByTestId("title-search").fill(title.name);
    await page.getByTestId("title-search-result").first().click();
    await page.getByTestId("record-status-DONE").click();
    assert.equal((await readTimeline(token, lang)).structuredContent.state, "empty_timeline");
    await page.getByTestId("record-save-initial").click();
    const result = await until(async () => {
      const loaded = await readTimeline(token, lang, { type: "movie" });
      return loaded.structuredContent.state === "loaded" && loaded;
    });
    assert.equal(result.structuredContent.recentLogs[0].title.name, title.name);
    console.log(`PASS ${lang}: new account, empty actions and permissions, browser return, explicit save and same-token lookup`);
  } finally {
    await context.close();
  }
}

async function storeBrowserSession(page, identity) {
  await page.evaluate((value) => {
    for (const [key, item] of Object.entries(value)) localStorage.setItem("watchlog." + key, item);
  }, identity);
}

async function driveExistingOptions(browser) {
  const context = await browserProfile(browser, "en");
  const page = await context.newPage();
  try {
    await page.goto(origin + "/en/about");
    await storeBrowserSession(page, otherBrowser);
    const before = onboarded.size;
    await page.goto(authorizeUrl("en", "current-browser"));
    await page.getByText("Your connected timeline has 0 records.", { exact: true }).waitFor();
    await page.getByRole("button", { name: "Connect my timeline from this browser" }).click();
    const activeToken = await exchange(page, "current-browser");
    assert.equal(tokens.get(activeToken).userId, otherBrowser.userId);
    assert.equal(onboarded.size, before);

    await page.goto(authorizeUrl("en", "other-device"));
    await page.getByText("I have a record connection code from another device", { exact: true }).click();
    await page.getByLabel("Record connection code").fill("WRONG");
    await page.getByRole("button", { name: "Connect with a code" }).click();
    await page.getByText(/couldn’t confirm that code/).waitFor();
    await page.getByLabel("Record connection code").fill("  otttest2  ");
    await page.getByRole("checkbox").check();
    await page.getByRole("button", { name: "Connect with a code" }).click();
    const pairedToken = await exchange(page, "other-device");
    assert.deepEqual(tokens.get(pairedToken), { userId: existing.userId, context: true });
    const result = await readTimeline(pairedToken, "en", { type: "book", place: "HOME", occasion: "ALONE" });
    assert.match(result.content[0].text, /A fixture book.*Fixture note/);
    const resource = await rpc(pairedToken, "en", "resources/read", { uri: "ui://ottline/ai-timeline.html" });
    const frame = await mountWidget(page, "en", resource.contents[0].text);
    await renderWidgetResult(page, result);
    const card = frame.locator("article").filter({ hasText: book.name });
    await card.getByText(/Fixture note/).waitFor();
    const coverUrl = new URL(await card.locator("img").getAttribute("src"));
    assert.equal(coverUrl.origin, "https://books.google.com");
    assert.equal(coverUrl.searchParams.get("id"), "book-fixture");
    assert.equal(coverUrl.searchParams.has("token"), false);
    await page.goto(origin + "/en/about");
    assert.equal(await page.evaluate(() => localStorage.getItem("watchlog.userId")), otherBrowser.userId);

    await page.goto(authorizeUrl("en", "denial"));
    await page.getByRole("button", { name: "Don’t connect" }).click();
    await page.waitForURL(`${callback}**`);
    assert.equal(new URL(page.url()).searchParams.get("error"), "access_denied");
    assert.equal(new URL(page.url()).searchParams.get("state"), "denial");
    assert.equal(onboarded.size, before);
    console.log("PASS existing zero-record browser, other-device code without switching accounts, consented book and cover, and denial");
  } finally {
    await context.close();
  }
}

async function driveLocalSync(browser) {
  const context = await browserProfile(browser, "en");
  const page = await context.newPage();
  const recordId = randomUUID();
  const historyId = randomUUID();
  try {
    await page.goto(origin + "/en/account");
    await page.getByText(/Leave your first record to make a recommendation/).waitFor();
    await page.evaluate(async ({ recordId, historyId, title }) => {
      const db = await new Promise((resolve, reject) => {
        const open = indexedDB.open("watchlog");
        open.onsuccess = () => resolve(open.result);
        open.onerror = () => reject(open.error);
      });
      const now = "2026-12-06T10:00:00Z";
      await new Promise((resolve, reject) => {
        const tx = db.transaction(["logs", "history"], "readwrite");
        tx.objectStore("logs").put({ id: recordId, title, titleId: title.id, status: "DONE", spoiler: false, watchedAt: now, createdAt: now, updatedAt: now });
        tx.objectStore("history").put({ id: historyId, logId: recordId, recordedAt: now, status: "DONE", spoiler: false, watchedAt: now });
        tx.oncomplete = resolve;
        tx.onerror = () => reject(tx.error);
      });
      db.close();
    }, { recordId, historyId, title });
    await page.goto(authorizeUrl("en", "local-records"));
    await page.getByText("Sync 1 record and their edit history from this browser before connecting.", { exact: true }).waitFor();
    assert.ok(!snapshots.some((input) => input.mode === "local_sync"), "check does not transmit the local snapshot");
    await page.getByRole("button", { name: "Connect my timeline from this browser" }).click();
    const token = await exchange(page, "local-records");
    const sent = snapshots.find((input) => input.mode === "local_sync").snapshot;
    assert.equal(sent.logs[0].id, recordId);
    assert.equal(sent.logs[0].createdAt, "2026-12-06T10:00:00Z");
    assert.equal(sent.history[0].id, historyId);
    assert.equal(sent.titles[0].id, title.id);
    assert.equal((await readTimeline(token, "en")).structuredContent.recentLogs[0].title.name, title.name);
    console.log("PASS explicit local synchronization with preserved record, title and history IDs");
  } finally {
    await context.close();
  }
}

await new Promise((resolve, reject) => {
  server.once("error", reject);
  server.listen(Number(new URL(backend).port), "127.0.0.1", resolve);
});
const web = spawn(process.execPath, ["../../node_modules/next/dist/bin/next", "start", "--port", new URL(origin).port], {
  cwd: webRoot,
  env: { ...process.env, BACKEND_URL: backend, PUBLIC_AI_ORIGIN: origin, NEXT_TELEMETRY_DISABLED: "1" },
  stdio: "inherit",
});
let browser;
try {
  await until(() => fetch(origin + "/.well-known/oauth-protected-resource/mcp").then((r) => r.ok).catch(() => false));
  assert.equal((await fetch(resource)).status, 401);
  const metadata = await (await fetch(origin + "/.well-known/oauth-authorization-server/ai/oauth")).json();
  assert.equal(metadata.issuer, issuer);
  await checkApprovalLanguage();
  browser = await chromium.launch();
  for (const lang of ["ko", "en"]) await driveFirstRecord(browser, lang);
  await driveExistingOptions(browser);
  await driveLocalSync(browser);
  assert.ok(decisionCount >= 6);
} finally {
  await browser?.close();
  if (web.exitCode === null) {
    const closed = once(web, "exit");
    web.kill("SIGTERM");
    await closed;
  }
  await new Promise((resolve) => server.close(resolve));
}
