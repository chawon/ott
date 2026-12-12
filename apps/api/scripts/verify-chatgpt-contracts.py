"""Exercise the submitted and public AI HTTP contracts against an isolated API."""

import argparse
import base64
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
import secrets
import time
from urllib.error import HTTPError
from urllib.parse import parse_qs, urlencode, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener
from uuid import uuid4


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--base-url", required=True)
args = parser.parse_args()
base_url = urlsplit(args.base_url)
assert base_url.scheme == "http" and base_url.hostname == "127.0.0.1", "Use a local test server"

CALLBACK = "https://ai-client.example/callback"
STATE = "test code + state"
SUBMITTED = "/oauth/chatgpt"
PUBLIC = "/oauth/ai"
SUBMITTED_RESOURCE = "https://chatgpt-verify.example/mcp"
RESOURCE = "https://ai-verify.example/mcp"
SUBMITTED_TIMELINE = "/api/chatgpt/timeline/logs"
TIMELINE = "/api/ai/timeline/logs"
DEVICES = "/api/auth/devices"
ORPHAN_LOG = "9348e2d0-18f1-4cd8-854e-4e41ec0c0001"
REVIEW_CODE = "RTQA24AB"
BASIC_FIELDS = {"title", "status", "rating", "ott", "watchedAt"}
CONTEXT = {"note": "Synthetic context", "place": "HOME", "occasion": "ALONE"}
WATCHED_AT = "2026-10-07T15:15:00Z"


class StopRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def request(path, *, method="GET", auth=None, token=None, body=None, form=None, expect=200, extra=None):
    headers = {"Accept": "application/json", "User-Agent": "ottline-api-verifier"}
    if extra:
        headers.update(extra)
    if auth:
        headers.update({"X-User-Id": auth["userId"], "X-Device-Id": auth["deviceId"]})
    if token:
        headers["Authorization"] = "Bearer " + token
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    if form is not None:
        headers["Content-Type"] = "application/x-www-form-urlencoded"
        data = urlencode(form).encode()
    try:
        response = build_opener(StopRedirect()).open(
            Request(args.base_url.rstrip("/") + path, data, headers, method=method), timeout=15
        )
    except HTTPError as error:
        response = error
    with response:
        assert response.status == expect, f"{method} expected {expect}, received {response.status}"
        if "application/json" in response.headers.get("Content-Type", ""):
            return response.headers, json.load(response)
        return response.headers, None


def register(prefix):
    _, client = request(prefix + "/register", method="POST", expect=201, body={
        "redirect_uris": [CALLBACK], "token_endpoint_auth_method": "none",
    })
    return client


def authorization(client_id, resource):
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
    return {
        "client_id": client_id, "redirect_uri": CALLBACK, "resource": resource, "response_type": "code",
        "scope": "timeline.read", "code_challenge": challenge, "code_challenge_method": "S256", "state": STATE,
    }, verifier


def approve(prefix, client_id, resource, *, auth=None, pairing_code=None, review=False, context=False):
    params, verifier = authorization(client_id, resource)
    form = {"decision": "approve", **params}
    if review:
        form.update({"login_method": "review", "review_username": "api-test-reviewer",
                     "review_password": "api-test-review-password"})
    elif pairing_code is not None:
        form.update({"login_method": "code", "pairing_code": pairing_code})
    else:
        form["login_method"] = "browser"
    if context:
        form["include_context"] = "true"
    headers, _ = request(prefix + "/authorize/decision", method="POST", auth=auth, form=form, expect=303)
    redirect = urlsplit(headers["Location"])
    query = parse_qs(redirect.query)
    assert redirect._replace(query="").geturl() == CALLBACK and query["state"] == [STATE]
    _, grant = request(prefix + "/token", method="POST", form={
        "grant_type": "authorization_code", "client_id": client_id, "code": query["code"][0],
        "redirect_uri": CALLBACK, "resource": resource, "code_verifier": verifier,
    })
    assert grant["scope"] == "timeline.read" and grant["expires_in"] == 6
    return grant


def issue_public(client_id, **options):
    return approve(PUBLIC, client_id, RESOURCE, **options)


def first_session(params, key, mode, snapshot=None, expect=200):
    payload = {"authorization": params, "mode": mode}
    if snapshot is not None:
        payload["snapshot"] = snapshot
    _, response = request(PUBLIC + "/onboarding", method="POST", body=payload,
                          extra={"Idempotency-Key": key}, expect=expect)
    return response


def load_logs(token, query="", expect=200):
    _, result = request(TIMELINE + query, token=token, expect=expect)
    return result


def public_devices(account):
    _, devices = request(DEVICES, auth=account)
    return [device["id"] for device in devices if device["os"] == "AI"]


def put_log(account, title, title_type="movie", **context):
    _, log = request("/api/logs", method="POST", auth=account, body={
        "titleType": title_type, "titleName": title, "status": "DONE", "watchedAt": WATCHED_AT, **context,
    })
    return log


def assert_invalid_token(token, endpoint=TIMELINE):
    headers, body = request(endpoint, token=token, expect=401)
    assert body == {"error": "invalid_token"}
    assert "invalid_token" in headers["WWW-Authenticate"]


_, reviewer = request("/api/auth/pair", method="POST", body={"code": REVIEW_CODE})
review_log = put_log(reviewer, "Submitted regression series", "series", seasonNumber=2, episodeNumber=3, **CONTEXT)
submitted = register(SUBMITTED)
submitted_id = submitted["client_id"]
assert submitted["grant_types"] == ["authorization_code"]
params, _ = authorization(submitted_id, SUBMITTED_RESOURCE)
_, approval = request(SUBMITTED + "/authorize/prepare?" + urlencode(params))
assert approval["reviewAvailable"] is True
_, rejected = request(SUBMITTED + "/authorize/prepare?" + urlencode({**params, "code_challenge_method": "plain"}),
                      expect=400)
assert rejected == {"error": "invalid_request", "reason": "invalid_pkce", "field": "code_challenge_method"}
submitted_grant = approve(SUBMITTED, submitted_id, SUBMITTED_RESOURCE, review=True, context=True)
assert "refresh_token" not in submitted_grant
_, submitted_body = request(SUBMITTED_TIMELINE, token=submitted_grant["access_token"])
assert len(submitted_body) == 1 and set(submitted_body[0]) == BASIC_FIELDS
assert submitted_body[0]["title"]["name"] == "Submitted regression series"
assert_invalid_token(submitted_grant["access_token"])
print("PASS submitted ChatGPT review login, PKCE, basic wire schema and public resource isolation")

_, metadata = request(PUBLIC + "/.well-known/oauth-authorization-server")
assert metadata["issuer"] == "https://ai-verify.example/ai/oauth"
assert metadata["code_challenge_methods_supported"] == ["S256"]
assert metadata["grant_types_supported"] == ["authorization_code", "refresh_token"]
assert metadata["protected_resources"] == [RESOURCE]
request(PUBLIC + "/register", method="POST", expect=400,
        body={"redirect_uris": ["http://ai-client.example/callback"]})
client = register(PUBLIC)
assert client["grant_types"] == metadata["grant_types_supported"]
client_id = client["client_id"]
assert register(PUBLIC)["client_id"] != client_id
params, _ = authorization(client_id, RESOURCE)
prepare = PUBLIC + "/authorize/prepare?" + urlencode(params)
_, browserless = request(prepare)
assert browserless["browser"] == {"status": "unavailable"}
request(prepare, auth={"userId": str(uuid4()), "deviceId": str(uuid4())}, expect=401)

empty_key = secrets.token_urlsafe(32)
with ThreadPoolExecutor(max_workers=2) as parallel:
    pending = [parallel.submit(first_session, params, empty_key, "empty") for _ in range(2)]
    empty, retry = [future.result() for future in pending]
assert empty == retry
assert first_session(params, empty_key, "local_sync", {"titles": [], "logs": [], "history": []}, expect=409) == {
    "error": "onboarding_conflict"
}
assert request(prepare, auth=empty)[1]["browser"] == {"status": "active", "recordCount": 0}
assert request("/api/logs", auth=empty)[1] == []
assert public_devices(empty) == []
headers, _ = request(PUBLIC + "/authorize/decision", method="POST", auth=empty,
                     form={"decision": "deny", **params}, expect=303)
assert parse_qs(urlsplit(headers["Location"]).query) == {"state": [STATE], "error": ["access_denied"]}
assert public_devices(empty) == []
blank_grant = issue_public(client_id, auth=empty)
blank_token = blank_grant["access_token"]
assert_invalid_token(blank_token, SUBMITTED_TIMELINE)
assert load_logs(blank_token) == {"items": [], "emptyReason": "empty_timeline"}
assert load_logs(blank_token, "?sort=history&limit=1") == {"items": [], "emptyReason": "empty_timeline"}
assert load_logs(blank_token, "?status=DONE") == {"items": [], "emptyReason": "no_matches"}
for query in ("?place=HOME", "?occasion=ALONE"):
    assert load_logs(blank_token, query, 403) == {"error": "context_consent_required"}
put_log(empty, "First record from the original browser")
first_items = load_logs(blank_token)["items"]
assert len(first_items) == 1 and first_items[0]["title"]["name"] == "First record from the original browser"
print("PASS new empty account, concurrent retry, active empty browser, denial, empty reasons and first save")

title_id, log_id, history_id, deleted_id = [str(uuid4()) for _ in range(4)]
payload = {"titleId": title_id, "status": "DONE", "watchedAt": WATCHED_AT, **CONTEXT}
local = {
    "titles": [{"id": title_id, "op": "upsert", "updatedAt": WATCHED_AT,
                "payload": {"type": "movie", "name": "Synthetic local history"}}],
    "logs": [
        {"id": log_id, "createdAt": WATCHED_AT, "updatedAt": WATCHED_AT, "deletedAt": None,
         "payload": payload},
        {"id": deleted_id, "updatedAt": WATCHED_AT, "deletedAt": WATCHED_AT, "payload": payload},
    ],
    "history": [{"id": history_id, "logId": log_id, "recordedAt": WATCHED_AT, "status": "IN_PROGRESS",
                 "note": "Earlier synthetic revision", "spoiler": False, "watchedAt": WATCHED_AT}],
}
key = secrets.token_urlsafe(32)
local_browser = first_session(params, key, "local_sync", local)
assert first_session(params, key, "local_sync", local) == local_browser
overlap = {"titles": local["titles"], "logs": [{**local["logs"][0], "id": ORPHAN_LOG}], "history": []}
assert first_session(params, secrets.token_urlsafe(32), "local_sync", overlap, expect=409) == {
    "error": "onboarding_conflict"
}
assert request(prepare, auth=local_browser)[1]["browser"] == {"status": "active", "recordCount": 1}
_, local_logs = request("/api/logs", auth=local_browser)
assert len(local_logs) == 1 and local_logs[0]["id"] == log_id
history_path = "/api/logs/" + log_id + "/history"
_, revisions = request(history_path, auth=local_browser)
assert len(revisions) == 1 and revisions[0]["id"] == history_id
request(history_path, expect=401)
request(history_path, auth={**local_browser, "deviceId": empty["deviceId"]}, expect=401)
assert request(history_path, auth=empty)[1] == []
assert request("/api/logs/" + deleted_id + "/history", auth=local_browser)[1] == []
assert request(history_path + "?limit=1", auth=local_browser)[1] == revisions
_, paired_reader = request("/api/auth/pair", method="POST", body={"code": local_browser["pairingCode"]})
assert request(history_path, auth=paired_reader)[1] == revisions
request(DEVICES + "/" + paired_reader["deviceId"], method="DELETE", auth=local_browser)
request(history_path, auth=paired_reader, expect=401)
assert request(history_path, auth=local_browser)[1] == revisions
print("PASS revision history on active devices, account isolation and unlink")

change = {"id": log_id, "updatedAt": WATCHED_AT, "op": "upsert", "payload": payload}
_, own_replay = request("/api/sync/push", method="POST", auth=local_browser, body={"changes": {"logs": [change]}})
assert own_replay == {"accepted": [log_id], "rejected": []}
assert request(history_path, auth=local_browser)[1] == revisions
_, denied_cross_account = request("/api/sync/push", method="POST", auth=empty, body={"changes": {"logs": [{
    **change, "id": review_log["id"],
}]}})
assert denied_cross_account["accepted"] == [] and len(denied_cross_account["rejected"]) == 1

selected = issue_public(client_id, auth=local_browser, context=True)["access_token"]
filtered = load_logs(selected, "?place=HOME&occasion=ALONE")
assert filtered["emptyReason"] is None and len(filtered["items"]) == 1
assert {key: filtered["items"][0][key] for key in CONTEXT} == CONTEXT
assert load_logs(selected, "?place=THEATER") == {"items": [], "emptyReason": "no_matches"}
assert load_logs(selected, "?occasion=unlisted", expect=400) == {"error": "invalid_request"}

other = issue_public(client_id, auth=local_browser, pairing_code=reviewer["pairingCode"])["access_token"]
assert [item["title"]["name"] for item in load_logs(other)["items"]] == ["Submitted regression series"]
assert request("/api/logs", auth=local_browser)[1] == local_logs
assert load_logs(other, "?place=HOME", expect=403) == {"error": "context_consent_required"}
print("PASS local snapshot and history IDs, outbox server replay, account isolation and other-device code")

time.sleep(7)
assert_invalid_token(blank_token)
refresh = {"grant_type": "refresh_token", "client_id": client_id, "resource": RESOURCE,
           "refresh_token": blank_grant["refresh_token"]}
_, renewed = request(PUBLIC + "/token", method="POST", form=refresh)
assert renewed["access_token"] != blank_token and renewed["refresh_token"] != refresh["refresh_token"]
assert load_logs(renewed["access_token"])["items"] == first_items
assert request(PUBLIC + "/token", method="POST", form=refresh, expect=400)[1] == {"error": "invalid_grant"}
old_devices = public_devices(empty)
with ThreadPoolExecutor(max_workers=2) as parallel:
    futures = [parallel.submit(issue_public, client_id, auth=empty) for _ in range(2)]
    reconnected = [future.result() for future in futures]
assert len(old_devices) == 1 and public_devices(empty) == old_devices
request(DEVICES + "/" + old_devices[0], method="DELETE", auth=empty)
assert_invalid_token(renewed["access_token"])
for grant in [renewed, *reconnected]:
    form = {**refresh, "refresh_token": grant["refresh_token"]}
    assert request(PUBLIC + "/token", method="POST", form=form, expect=400)[1] == {"error": "invalid_grant"}
assert public_devices(empty) == []
assert len(request("/api/logs", auth=empty)[1]) == 1
assert len(request("/api/logs", auth=local_browser)[1]) == 1
print("PASS access expiry, refresh rotation, concurrent reconnect and immediate access/refresh revocation")
