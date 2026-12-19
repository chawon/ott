import assert from "node:assert/strict";
import { createHmac } from "node:crypto";
import { createServer } from "node:http";

const baseUrl = new URL(process.env.WEB_RUNTIME_URL ?? "http://127.0.0.1:3000");
assert.ok(
  baseUrl.protocol === "http:" &&
    ["127.0.0.1", "localhost", "[::1]"].includes(baseUrl.hostname),
  "MCP verification must use a local server",
);

const backendUrl = new URL(process.env.MCP_TEST_BACKEND_URL);
assert.ok(
  backendUrl.protocol === "http:" &&
    ["127.0.0.1", "localhost", "[::1]"].includes(backendUrl.hostname),
  "MCP fixture must use a local backend",
);
assert.equal(new URL(process.env.BACKEND_URL).origin, backendUrl.origin);
const secret = process.env.CHATGPT_APP_SECRET;
assert.ok(secret, "The local verification server must have a test signing key");
assert.equal(process.env.CHATGPT_PUBLIC_ORIGIN, baseUrl.origin);

const userId = "11111111-1111-4111-8111-111111111111";
const deviceId = "22222222-2222-4222-8222-222222222222";
const rawCovers = [
  "https://image.tmdb.org/t/p/original/demo.jpg?tracking=private-marker",
  "https://books.google.com/books/content?id=demo&token=private-marker",
  "https://unapproved.invalid/cover.jpg?tracking=private-marker",
];
const covers = [
  "https://image.tmdb.org/t/p/w185/demo.jpg",
  "https://books.google.com/books/content?id=demo&printsec=frontcover&img=1&zoom=1",
  null,
];
const summaries = [
  {
    title: { type: "movie", name: "Harbor Lights", year: 2026, posterUrl: covers[0] },
    status: "DONE",
    rating: 5,
    ott: "Netflix",
    watchedAt: "2026-12-04",
  },
  {
    title: { type: "book", name: "Paper Echo", year: 2025, posterUrl: covers[1] },
    status: "DONE",
    rating: 3,
    ott: "Kindle",
    watchedAt: "2026-12-03",
  },
  {
    title: { type: "series", name: "Signal Room", year: null, posterUrl: covers[2] },
    status: "IN_PROGRESS",
    rating: null,
    ott: null,
    watchedAt: "2026-12-02",
  },
];
const privateFields = {
  note: "private-memo-marker",
  place: "private-place-marker",
  occasion: "private-occasion-marker",
  id: "private-log-id",
  userId,
  deviceId,
};
const requests = [];
const activeTokens = new Set();
const contextTokens = new Set();
const approvalDecisions = [];
const callback = "https://client.example/callback?fixture=1";
const chatGptCallback = "https://chatgpt.com/connector/oauth/runtime-fixture";
const chatGptClient = "synthetic-chatgpt-client";
const acceptedPairingCode = "MOCKCODE";
const oauthParams = {
  client_id: "synthetic-client",
  redirect_uri: callback,
  response_type: "code",
  code_challenge: "a".repeat(43),
  code_challenge_method: "S256",
  resource: `${baseUrl.origin}/chatgpt/mcp`,
  scope: "timeline.read",
  state: "qa&connect",
};
let reviewAvailable = true;
let registeredClientName = "ChatGPT";
let fixtureMode = "normal";
const backend = createServer(async (request, response) => {
  const url = new URL(request.url, backendUrl);
  if (url.pathname.startsWith("/oauth/chatgpt/authorize/")) {
    const step = url.pathname.split("/").at(-1);
    let params = url.searchParams;
    if (step === "decision") {
      const chunks = [];
      for await (const chunk of request) chunks.push(chunk);
      params = new URLSearchParams(Buffer.concat(chunks).toString());
    }
    const json = (status, value) => response.writeHead(status, {
      "content-type": "application/json",
    }).end(JSON.stringify(value));
    const error = (reason, field) => json(400, { error: "invalid_request", reason, field });
    assert.ok(!params.has("ui_locales"), "Locale is picked by Web");
    const registeredParams = params.get("client_id") === chatGptClient
      ? { ...oauthParams, client_id: chatGptClient, redirect_uri: chatGptCallback }
      : oauthParams;
    for (const [key, expected] of Object.entries(registeredParams)) {
      if (params.get(key) !== expected) return error("invalid_request", key);
    }
    if (step === "prepare" && request.method === "GET") {
      assert.deepEqual(Object.fromEntries(params), registeredParams);
      const browser = request.headers["x-user-id"] === userId && request.headers["x-device-id"] === deviceId
        ? { status: "active", recordCount: 3 } : { status: "unavailable" };
      return json(200, { clientName: registeredClientName, scopes: ["timeline.read"], reviewAvailable, browser });
    }
    assert.equal(request.method, "POST");
    assert.match(request.headers["content-type"], /^application\/x-www-form-urlencoded/);
    approvalDecisions.push({
      method: params.get("login_method"),
      context: params.get("include_context"),
      requested: params.get("decision"),
    });
    const target = new URL(registeredParams.redirect_uri);
    if (params.get("decision") === "deny") {
      target.searchParams.set("error", "access_denied");
    } else {
      if (params.get("login_method") === "review") {
        if (params.get("review_username") !== "reviewer-fixture" || params.get("review_password") !== "reviewer-only") {
          return error("invalid_review_credentials", "review_credentials");
        }
      } else if (params.get("pairing_code") !== acceptedPairingCode) {
        return error("invalid_pairing_code", "pairing_code");
      }
      target.searchParams.set("code", "fixture-code");
    }
    target.searchParams.set("state", params.get("state"));
    response.writeHead(303, { location: target.href }).end();
    return;
  }
  requests.push({ method: request.method, url, headers: request.headers });
  if (request.method !== "GET" || url.pathname !== "/api/chatgpt/timeline/v2/logs") {
    response.writeHead(404).end();
    return;
  }
  const token = request.headers.authorization?.slice("Bearer ".length);
  if (!activeTokens.has(token)) {
    response.writeHead(401, {
      "content-type": "application/json",
      "www-authenticate": 'Bearer error="invalid_token"',
    }).end('{"error":"invalid_token"}');
    return;
  }
  if (fixtureMode === "insufficient_scope") {
    response.writeHead(403, { "content-type": "application/json" })
      .end('{"error":"insufficient_scope"}');
    return;
  }
  if (fixtureMode === "unavailable") {
    response.writeHead(503).end("backend-private-error-marker");
    return;
  }
  const { searchParams } = url;
  const type = searchParams.get("titleType");
  const status = searchParams.get("status");
  const ott = searchParams.get("ott");
  const place = searchParams.get("place");
  const occasion = searchParams.get("occasion");
  const context = contextTokens.has(token);
  if ((place || occasion) && !context && fixtureMode !== "ignores_context_consent") {
    response.writeHead(403, { "content-type": "application/json" })
      .end('{"error":"context_consent_required"}');
    return;
  }
  const records = summaries.flatMap((log, index) => {
    if ((type && log.title.type !== type) || (status && log.status !== status) || (ott && log.ott !== ott)) {
      return [];
    }
    const details = index === 0 ? { note: "Synthetic note", place: "THEATER", occasion: "FAMILY" } : {};
    if (context && ((place && place !== details.place) || (occasion && occasion !== details.occasion))) return [];
    return [{
      ...log,
      ...privateFields,
      ...(context ? { note: null, place: null, occasion: null, ...details } : {}),
      title: { ...log.title, posterUrl: rawCovers[index], id: "private-title-id" },
    }];
  }).slice(0, Number(searchParams.get("limit")));
  const items = fixtureMode === "empty" ? [] : records;
  const emptyReason = items.length ? null : type || status || ott || place || occasion ? "no_matches" : "empty_timeline";
  response.writeHead(200, { "content-type": "application/json" });
  response.end(JSON.stringify({ items, emptyReason }));
});

function accessToken(overrides = {}) {
  const now = Math.floor(Date.now() / 1000);
  const payload = Buffer.from(
    JSON.stringify({
      type: "access",
      iss: `${baseUrl.origin}/chatgpt/oauth`,
      aud: `${baseUrl.origin}/chatgpt/mcp`,
      cid: "local-verification-client",
      uid: userId,
      did: deviceId,
      scp: ["timeline.read"],
      sub: userId,
      iat: now,
      exp: now + 300,
      ...overrides,
    }),
  ).toString("base64url");
  const signature = createHmac("sha256", secret)
    .update(payload)
    .digest("base64url");
  return `ottcg.v1.${payload}.${signature}`;
}

let id = 0;
let protocolVersion;
async function rpc(method, params, token, locale = "en") {
  const requestId = ++id;
  const response = await fetch(new URL("/chatgpt/mcp", baseUrl), {
    method: "POST",
    headers: {
      "content-type": "application/json",
      accept: "application/json, text/event-stream",
      "accept-language": locale,
      ...(protocolVersion ? { "mcp-protocol-version": protocolVersion } : {}),
      ...(token ? { authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify({ jsonrpc: "2.0", id: requestId, method, params }),
    signal: AbortSignal.timeout(15_000),
  });
  assert.equal(response.status, 200, `${method}: HTTP ${response.status}`);
  assert.equal(response.headers.get("cache-control"), "no-store");
  const payload = await response.json();
  assert.equal(payload.jsonrpc, "2.0");
  assert.equal(payload.id, requestId);
  return payload;
}

function assertReconnect(result, error) {
  assert.equal(result.isError, true);
  assert.deepEqual(result.structuredContent, {
    authRequired: true,
    scopes: ["timeline.read"],
    mode: "signed_out",
    state: error,
  });
  const challenge = result._meta["mcp/www_authenticate"][0];
  assert.ok(challenge.includes(`resource_metadata="${baseUrl.origin}/.well-known/oauth-protected-resource/chatgpt/mcp"`));
  assert.ok(challenge.includes('scope="timeline.read"'));
  assert.ok(challenge.includes(`error="${error}"`));
}

async function verifyApproval() {
  const authorize = new URL("/chatgpt/oauth/authorize", baseUrl);
  const formAction = (headers) => headers.get("content-security-policy")
    .split("; ").find((directive) => directive.startsWith("form-action "));
  const send = async (fields, { method = "GET", locale = "ko", status = 200 } = {}) => {
    const url = new URL(authorize);
    const params = new URLSearchParams({ ...oauthParams, ...fields });
    if (method === "GET") url.search = params.toString();
    const response = await fetch(url, {
      method,
      body: method === "POST" ? params : undefined,
      headers: { "accept-language": locale },
      redirect: "manual",
    });
    assert.equal(response.status, status);
    assert.equal(response.headers.get("cache-control"), "no-store");
    assert.equal(response.headers.get("referrer-policy"), "no-referrer");
    assert.equal(response.headers.get("x-robots-tag"), "noindex, nofollow");
    assert.equal(response.headers.get("x-frame-options"), "DENY");
    assert.equal(response.headers.get("x-content-type-options"), "nosniff");
    const policy = response.headers.get("content-security-policy").split("; ");
    for (const directive of ["default-src 'none'", "script-src 'self'", "connect-src 'self'", "base-uri 'none'", "frame-ancestors 'none'"]) {
      assert.ok(policy.includes(directive));
    }
    return { html: await response.text(), headers: response.headers };
  };
  const { html: english } = await send({ ui_locales: "fr en-GB ko" });
  assert.match(english, /<html lang="en">/);
  assert.match(english, /<h1>Connect your timeline to ChatGPT\?<\/h1>/);
  assert.match(english, /Record connection code/);
  assert.match(english, /Notes, places, and occasions are shared only if you opt in/);
  assert.match(english, /id="include-context" type="checkbox" autocomplete="off">/);
  assert.match(english, /<script type="module" src="\/chatgpt-approval.js"/);
  assert.match(english, /Connected devices in My space/);
  assert.match(english, /<details class="approval-review surface">/);
  assert.match(english, /qa&amp;connect/);
  assert.doesNotMatch(english, /Redirect URI|Resource server|Requested scopes/);
  const { html: korean, headers } = await send({}, { locale: "en;q=0.1, ko;q=0.9" });
  assert.match(korean, /<html lang="ko">/);
  assert.match(korean, /<h1>내 타임라인을 ‘ChatGPT’에 연결할까요\?<\/h1>/);
  assert.match(korean, /기록 연결 코드/);
  assert.equal(formAction(headers), "form-action 'self' https://client.example");

  for (const pairingCode of ["", "  ", "private-wrong-code"]) {
    const { html } = await send({
      pairing_code: pairingCode, decision: "approve", login_method: "code",
    }, { method: "POST", status: 400 });
    assert.match(html, pairingCode.trim() ? /코드를 확인하지 못했어요/ : /기록 연결 코드를 입력해 주세요/);
    assert.match(html, /aria-invalid="true" autofocus/);
    assert.doesNotMatch(html, /private-wrong-code/i);
  }
  const { html: reviewError } = await send({
    ui_locales: "en", decision: "approve", login_method: "review",
    review_username: "private-wrong-reviewer", review_password: "private-wrong-password",
  }, { method: "POST", status: 400 });
  assert.match(reviewError, /<details class="approval-review surface" open>/);
  assert.match(reviewError, /Check your reviewer username and password/);
  assert.doesNotMatch(reviewError, /private-wrong-/);

  for (const [fields, key, value] of [
    [{ decision: "approve", pairing_code: acceptedPairingCode }, "code", "fixture-code"],
    [{ decision: "approve", pairing_code: acceptedPairingCode.toLowerCase(), include_context: "true" }, "code", "fixture-code"],
    [{ decision: "approve", login_method: "review", review_username: "reviewer-fixture", review_password: "reviewer-only", include_context: "true" }, "code", "fixture-code"],
    [{ decision: "deny", include_context: "true" }, "error", "access_denied"],
  ]) {
    const { headers: redirect } = await send(fields, { method: "POST", status: 303 });
    const location = new URL(redirect.get("location"));
    assert.equal(location.origin, new URL(callback).origin);
    assert.equal(location.searchParams.get(key), value);
    assert.equal(location.searchParams.get("state"), oauthParams.state);
    assert.equal(location.searchParams.get("fixture"), "1");
    assert.equal(approvalDecisions.at(-1).context, fields.decision === "approve" ? fields.include_context ?? null : null);
  }

  const bridge = new URL("/chatgpt/oauth/authorize/bridge", baseUrl);
  const browserApproval = (origin) => fetch(bridge, {
    method: "POST", headers: { origin, "content-type": "application/json" },
    body: JSON.stringify({ operation: "prepare", authorization: oauthParams, identity: { userId, deviceId } }),
  });
  assert.equal((await browserApproval("https://client.example")).status, 403);
  const prepared = await browserApproval(baseUrl.origin);
  assert.equal(prepared.status, 200);
  assert.equal(prepared.headers.get("cache-control"), "no-store");
  assert.deepEqual((await prepared.json()).browser, { status: "active", recordCount: 3 });

  const { html: invalid, headers: invalidHeaders } = await send({
    redirect_uri: "https://unknown.invalid/callback",
  }, { status: 400 });
  assert.doesNotMatch(invalid, /<form|unknown\.invalid/);
  assert.equal(invalidHeaders.get("location"), null);
  assert.equal(formAction(invalidHeaders), "form-action 'self'");

  const chatGptFields = { client_id: chatGptClient, redirect_uri: chatGptCallback };
  const chatGptFormAction = "form-action 'self' https://chatgpt.com https://platform.openai.com";
  const { headers: portalForm } = await send(chatGptFields);
  assert.equal(formAction(portalForm), chatGptFormAction);
  const { headers: portalRedirect } = await send({
    ...chatGptFields, decision: "approve", pairing_code: "  mOcKcOdE  ",
  }, { method: "POST", status: 303 });
  assert.equal(formAction(portalRedirect), chatGptFormAction);
  const portalLocation = new URL(portalRedirect.get("location"));
  assert.equal(portalLocation.origin + portalLocation.pathname, chatGptCallback);
  assert.equal(portalLocation.searchParams.get("code"), "fixture-code");
  assert.equal(portalLocation.searchParams.get("state"), oauthParams.state);
  for (const rejectedFields of [
    { redirect_uri: "https://platform.openai.com/unregistered-callback" },
    { redirect_uri: "https://chatgpt.com/connector/oauth/unregistered-fixture" },
    { code_challenge_method: "plain" },
  ]) {
    const { headers: rejected } = await send({
      ...chatGptFields, ...rejectedFields, decision: "approve", pairing_code: acceptedPairingCode,
    }, { method: "POST", status: 400 });
    assert.equal(rejected.get("location"), null);
    assert.equal(formAction(rejected), "form-action 'self'");
  }
  reviewAvailable = false;
  const { html: codesOnly } = await send({});
  assert.doesNotMatch(codesOnly, /review_password|app review only|앱 심사자 전용 로그인/);
  assert.match(codesOnly, /id="code-approval"/);

  registeredClientName = 'Watch Club <Books> & "Film" $&';
  const escapedName = "Watch Club &lt;Books&gt; &amp; &quot;Film&quot; $&amp;";
  for (const locale of ["ko", "en"]) {
    const fields = { client_name: "Untrusted query label", ui_locales: locale };
    const { html } = await send(fields);
    const title = locale === "ko"
      ? `내 타임라인을 ‘${escapedName}’에 연결할까요?`
      : `Connect your timeline to ${escapedName}?`;
    assert.ok(html.includes(`<h1>${title}</h1>`));
    assert.ok(html.includes(`<title>${title} · ottline</title>`));
    assert.doesNotMatch(html, /<Books>|ChatGPT|Untrusted query label/);
    const { html: retried } = await send({
      ...fields, decision: "approve", pairing_code: "incorrect-code",
    }, { method: "POST", status: 400 });
    assert.ok(retried.includes(`<h1>${title}</h1>`));
    assert.doesNotMatch(retried, /<Books>|ChatGPT|Untrusted query label/);
  }
  registeredClientName = " ";
  const { html: unnamed } = await send({ ui_locales: "en" });
  assert.match(unnamed, /<h1>Connect your timeline to an unnamed app\?<\/h1>/);

  console.log("PASS: Web OAuth approval, exact registered redirect and PKCE forwarding, restricted portal CSP, connection-code normalization, KO/EN localized errors and reviewer credentials");
}

await new Promise((resolve, reject) => {
  backend.once("error", reject);
  backend.listen(Number(backendUrl.port), backendUrl.hostname, resolve);
});
try {
  await verifyApproval();
  const metadata = await (await fetch(new URL("/.well-known/oauth-authorization-server/chatgpt/oauth", baseUrl))).json();
  assert.deepEqual(metadata.grant_types_supported, ["authorization_code", "refresh_token"]);
  for (const requestedVersion of ["2025-06-18", "2025-11-25"]) {
    protocolVersion = undefined;
    requests.length = 0;
    activeTokens.clear();
    contextTokens.clear();
    fixtureMode = "normal";
    const initialized = await rpc("initialize", {
      protocolVersion: requestedVersion,
      capabilities: {},
      clientInfo: { name: "ottline-dependency-verifier", version: "1.0.0" },
    });
    assert.equal(initialized.result?.serverInfo.name, "ottline-chatgpt");
    protocolVersion = initialized.result.protocolVersion;
    assert.equal(protocolVersion, requestedVersion);

    const tools = (await rpc("tools/list", {})).result?.tools;
    assert.equal(tools?.length, 1);
    const tool = tools[0];
    assert.equal(tool.name, "timeline.list_recent_logs");
    assert.equal(tool.annotations.readOnlyHint, true);
    assert.equal(tool.annotations.destructiveHint, false);
    assert.deepEqual(tool.securitySchemes, [
      { type: "oauth2", scopes: ["timeline.read"] },
    ]);
    assert.equal(tool.inputSchema.properties.limit.maximum, 50);
    assert.deepEqual(Object.keys(tool.inputSchema.properties).sort(), [
      "limit", "occasion", "ott", "place", "sort", "status", "type",
    ]);
    assert.equal(tool.inputSchema.additionalProperties, false);
    assert.equal(tool._meta.ui.resourceUri, "ui://ottline/chatgpt.html");

    const resources = (await rpc("resources/list", {})).result?.resources;
    assert.ok(
      resources.some(
        (resource) => resource.uri === "ui://ottline/chatgpt.html",
      ),
    );
    const resource = await rpc("resources/read", {
      uri: "ui://ottline/chatgpt.html",
    });
    assert.match(resource.result.contents[0].mimeType, /^text\/html/);
    assert.match(resource.result.contents[0].text, /<html|<!doctype html/i);
    assert.match(resource.result.contents[0].text, /#f8f6f2[\s\S]+#15120f/);
    assert.ok(resource.result.contents[0].text.includes(`${baseUrl.origin}/fonts/PretendardVariable.woff2`));
    const { resourceDomains } = resource.result.contents[0]._meta.ui.csp;
    assert.ok(resourceDomains.includes("https://image.tmdb.org"));
    assert.ok(resourceDomains.includes("https://books.google.com"));
    assert.ok(resourceDomains.includes("https://t1.daumcdn.net"));
    assert.ok(!resourceDomains.includes("https://unapproved.invalid"));

    for (const token of [
      undefined,
      "invalid-access-token",
      accessToken({ exp: Math.floor(Date.now() / 1000) - 1 }),
      accessToken({ aud: `${baseUrl.origin}/another-resource` }),
      accessToken({ uid: "" }),
      `${accessToken()}tampered`,
    ]) {
      const called = await rpc(
        "tools/call",
        { name: tool.name, arguments: { limit: 1 } },
        token,
      );
      assertReconnect(called.result, "invalid_token");
    }
    const noScope = await rpc(
      "tools/call",
      { name: tool.name, arguments: {} },
      accessToken({ scp: [] }),
    );
    assertReconnect(noScope.result, "insufficient_scope");
    assert.equal(requests.length, 0, "Rejected tokens never reach the backend");

    const koreanAuth = await rpc(
      "tools/call",
      { name: tool.name, arguments: {} },
      undefined,
      "ko",
    );
    assert.match(koreanAuth.result.content[0].text, /연결/);

    const invalid = await rpc("tools/call", {
      name: tool.name,
      arguments: { limit: 51 },
    });
    assert.equal(
      invalid.result?.isError,
      true,
      "Invalid tool input is rejected",
    );
    assert.match(invalid.result.content[0].text, /limit/);
    assert.equal(invalid.result.structuredContent?.authRequired, undefined);
    assert.equal(
      requests.length,
      0,
      "Invalid arguments never reach the backend",
    );

    const unknown = await rpc("tools/call", {
      name: "timeline.unknown_tool",
      arguments: {},
    });
    assert.equal(
      unknown.error?.code,
      -32602,
      "SDK 2 rejects unknown tools as invalid params",
    );
    assert.equal(requests.length, 0, "Unknown tools never reach the backend");

    const token = accessToken();
    activeTokens.add(token);
    const loaded = await rpc(
      "tools/call",
      { name: tool.name, arguments: {} },
      token,
    );
    assert.equal(loaded.result.isError, undefined);
    assert.deepEqual(loaded.result.structuredContent, {
      mode: "oauth",
      state: "loaded",
      recentLogs: summaries,
    });
    assert.deepEqual(loaded.result.content[0].text.split("\n"), [
      "Loaded your recent records.",
      "Harbor Lights (2026) · Movie · Watched · 2026-12-04 · Excellent · Netflix",
      "Paper Echo (2025) · Book · Read · 2026-12-03 · Not bad · Kindle",
      "Signal Room · Series · Watching · 2026-12-02",
    ]);
    assert.doesNotMatch(JSON.stringify(loaded.result), /"note"|"place"|"occasion"|"deviceId"|"userId"|"id"|private-/);
    assert.ok(!JSON.stringify(loaded.result).includes(token));
    assert.equal(requests.at(-1).url.searchParams.get("limit"), "20");

    for (const type of ["movie", "series", "book"]) {
      const summary = summaries.find((log) => log.title.type === type);
      const filtered = await rpc(
        "tools/call",
        {
          name: tool.name,
          arguments: {
            limit: 1,
            type,
            sort: "history",
            status: summary.status,
            ...(summary.ott ? { ott: summary.ott } : {}),
          },
        },
        token,
        "ko-KR, en;q=0.8",
      );
      assert.deepEqual(filtered.result.structuredContent, {
        mode: "oauth",
        state: "loaded",
        recentLogs: [summary],
      });
      assert.match(
        filtered.result.content[0].text,
        /최근 기록을 불러왔어요/,
      );
      if (type === "book") {
        assert.match(filtered.result.content[0].text, /책 · 읽었어요 · 2026-12-03 · 무난해요 · Kindle/);
      }
      assert.deepEqual(Object.fromEntries(requests.at(-1).url.searchParams), {
        limit: "1",
        titleType: type,
        sort: "history",
        status: summary.status,
        ...(summary.ott ? { ott: summary.ott } : {}),
      });
    }
    const beforePrivateSearch = requests.length;
    for (const filter of ["note", "place", "occasion", "q"]) {
      const rejected = await rpc(
        "tools/call",
        { name: tool.name, arguments: { [filter]: "private-search-value" } },
        token,
      );
      assert.equal(rejected.result.isError, true);
      assert.ok(!JSON.stringify(rejected.result).includes("private-search-value"));
    }
    assert.equal(requests.length, beforePrivateSearch, "Unsupported filters never reach the backend");
    for (const request of requests) {
      assert.equal(request.url.pathname, "/api/chatgpt/timeline/v2/logs");
      assert.equal(request.headers["x-user-id"], undefined);
      assert.equal(request.headers["x-device-id"], undefined);
      assert.ok(request.headers.authorization === `Bearer ${token}`, "API receives the original Bearer");
    }

    const locationFilter = { place: "THEATER", occasion: "FAMILY" };
    for (const locale of ["ko", "en"]) {
      const refused = (await rpc("tools/call", { name: tool.name, arguments: locationFilter }, token, locale)).result;
      assert.equal(refused.isError, true);
      assert.equal(refused.structuredContent.state, "context_consent_required");
      assert.deepEqual(refused.structuredContent.recentLogs, []);
      assert.equal(refused.structuredContent.firstRecordUrl, undefined);
      assert.equal(refused._meta?.["mcp/www_authenticate"], undefined);
      assert.match(refused.content[0].text, locale === "ko" ? /추가 동의/ : /additional consent/);
    }
    fixtureMode = "ignores_context_consent";
    const ignored = (await rpc("tools/call", { name: tool.name, arguments: locationFilter }, token)).result;
    assert.equal(ignored.structuredContent.state, "context_consent_required");
    assert.deepEqual(ignored.structuredContent.recentLogs, []);
    fixtureMode = "normal";

    const selected = accessToken({ ctx: true });
    activeTokens.add(selected);
    contextTokens.add(selected);
    const filteredContext = (await rpc("tools/call", { name: tool.name, arguments: { ...locationFilter, limit: 1 } }, selected)).result;
    assert.equal(filteredContext.structuredContent.state, "loaded");
    assert.deepEqual(filteredContext.structuredContent.recentLogs, [
      { ...summaries[0], note: "Synthetic note", place: "THEATER", occasion: "FAMILY" },
    ]);
    assert.match(filteredContext.content[0].text, /Theater.*Family.*Synthetic note/i);
    assert.deepEqual(Object.fromEntries(requests.at(-1).url.searchParams), { limit: "1", ...locationFilter });
    const unfilled = (await rpc("tools/call", { name: tool.name, arguments: { type: "book" } }, selected)).result;
    assert.deepEqual(unfilled.structuredContent.recentLogs, [summaries[1]]);
    const noMatches = (await rpc("tools/call", { name: tool.name, arguments: { place: "OFFICE" } }, selected)).result;
    assert.deepEqual(noMatches.structuredContent, { mode: "oauth", state: "no_matches", recentLogs: [] });
    assert.match(noMatches.content[0].text, /No records match these filters/);

    fixtureMode = "empty";
    const empty = await rpc(
      "tools/call",
      { name: tool.name, arguments: {} },
      token,
    );
    assert.deepEqual(empty.result.structuredContent, {
      mode: "oauth",
      state: "empty_timeline",
      recentLogs: [],
      firstRecordUrl: `${baseUrl.origin}/en/ai/first-record?utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_first_record`,
    });
    assert.match(empty.result.content[0].text, /Leave your first record/);
    const emptyKorean = await rpc("tools/call", {
      name: tool.name, arguments: { sort: "history", limit: 1 },
    }, token, "ko");
    assert.match(emptyKorean.result.content[0].text, /첫 기록 남기러 가기/);
    assert.equal(new URL(emptyKorean.result.structuredContent.firstRecordUrl).pathname, "/ai/first-record");

    activeTokens.delete(token);
    const revoked = await rpc("tools/call", { name: tool.name, arguments: {} }, token);
    assertReconnect(revoked.result, "invalid_token");
    assert.equal(requests.at(-1).url.pathname, "/api/chatgpt/timeline/v2/logs");
    activeTokens.add(token);
    fixtureMode = "insufficient_scope";
    const forbidden = await rpc("tools/call", { name: tool.name, arguments: {} }, token);
    assertReconnect(forbidden.result, "insufficient_scope");

    fixtureMode = "unavailable";
    const unavailable = await rpc(
      "tools/call",
      { name: tool.name, arguments: {} },
      token,
    );
    assert.equal(unavailable.result.isError, true);
    assert.deepEqual(unavailable.result.structuredContent, {
      mode: "oauth",
      state: "unavailable",
      recentLogs: [],
    });
    assert.equal(unavailable.result.structuredContent.authRequired, undefined);
    assert.ok(!JSON.stringify(unavailable.result).includes("backend-private-error-marker"));
    console.log(
      `PASS: MCP ${protocolVersion} read-only tool and resource, original and new inputs, optional context, localized empty and error states, original Bearer and revoked connection`,
    );
  }
} finally {
  await new Promise((resolve) => backend.close(resolve));
}
