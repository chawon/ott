"""Verify consent and device handling against an isolated API and PostgreSQL."""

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


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--base-url", required=True)
args = parser.parse_args()
base_url = urlsplit(args.base_url)
assert base_url.scheme == "http" and base_url.hostname == "127.0.0.1", "Use a local test server"

REDIRECT = "https://chatgpt-verify.example/callback"
RESOURCE = "https://chatgpt-verify.example/mcp"
TIMELINE = "/api/chatgpt/timeline/logs"
DEVICES = "/api/auth/devices"
BASIC_FIELDS = {"title", "status", "rating", "ott", "watchedAt"}
CONTEXT = {"note": "Synthetic context", "place": "HOME", "occasion": "ALONE"}


class StopRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def request(path, *, method="GET", auth=None, token=None, body=None, form=None, expect=200):
    headers = {"Accept": "application/json", "User-Agent": "ottline-chatgpt-verifier"}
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


def seed(titles):
    _, account = request("/api/auth/register", method="POST")
    for title, context in titles:
        request("/api/logs", method="POST", auth=account, body={
            "titleType": "movie", "titleName": title, "status": "DONE",
            "watchedAt": "2026-10-07T15:15:00Z", **context,
        })
    return account


def approve(account, client, *, context=False):
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
    state = "synthetic consent + state"
    form = {
        "client_id": client, "redirect_uri": REDIRECT, "resource": RESOURCE,
        "response_type": "code", "scope": "timeline.read", "decision": "approve",
        "code_challenge": challenge, "code_challenge_method": "S256", "state": state,
        "pairing_code": account["pairingCode"],
    }
    if context:
        form["include_context"] = "true"
    headers, _ = request("/oauth/chatgpt/authorize/decision", method="POST", form=form, expect=303)
    redirect = urlsplit(headers["Location"])
    params = parse_qs(redirect.query)
    assert redirect._replace(query="").geturl() == REDIRECT and params["state"] == [state]
    _, grant = request("/oauth/chatgpt/token", method="POST", form={
        "grant_type": "authorization_code", "client_id": client, "code": params["code"][0],
        "redirect_uri": REDIRECT, "resource": RESOURCE, "code_verifier": verifier,
    })
    assert grant["scope"] == "timeline.read" and grant["expires_in"] == 6
    return grant["access_token"]


def ai_devices(account):
    _, devices = request(DEVICES, auth=account)
    return [device["id"] for device in devices if device["os"] == "AI"]


def assert_invalid_token(token):
    headers, body = request(TIMELINE, token=token, expect=401)
    assert body == {"error": "invalid_token"}
    assert "invalid_token" in headers["WWW-Authenticate"]


first = seed([("Consent A1", CONTEXT), ("Consent A2", {})])
second = seed([("Consent B", CONTEXT)])
_, client = request("/oauth/chatgpt/register", method="POST", expect=201, body={
    "redirect_uris": [REDIRECT], "token_endpoint_auth_method": "none",
})
client_id = client["client_id"]
earlier = approve(first, client_id)
original_devices = ai_devices(first)
assert len(original_devices) == 1
_, basic = request(TIMELINE, token=earlier)
assert len(basic) == 2 and all(set(row) == BASIC_FIELDS for row in basic)
time.sleep(7)
assert_invalid_token(earlier)

with ThreadPoolExecutor(max_workers=2) as parallel:
    default_future = parallel.submit(approve, first, client_id)
    selected_future = parallel.submit(approve, first, client_id, context=True)
    default_access = default_future.result()
    selected_access = selected_future.result()
assert ai_devices(first) == original_devices

filters = "?place=HOME&occasion=ALONE"
_, still_basic = request(TIMELINE, token=default_access)
assert still_basic == basic
headers, denied = request(TIMELINE + filters, token=default_access, expect=403)
assert denied == {"error": "context_consent_required"}
assert headers.get("WWW-Authenticate") is None
_, selected = request(TIMELINE + filters, token=selected_access)
assert len(selected) == 1 and set(selected[0]) == BASIC_FIELDS | CONTEXT.keys()
assert selected[0]["title"]["name"] == "Consent A1" and selected[0]["watchedAt"] == "2026-10-08"
assert {key: selected[0][key] for key in CONTEXT} == CONTEXT
_, no_match = request(TIMELINE + "?place=THEATER&occasion=ALONE", token=selected_access)
assert no_match == []

other_access = approve(second, client_id, context=True)
_, other_records = request(TIMELINE + filters, token=other_access)
assert [row["title"]["name"] for row in other_records] == ["Consent B"]
assert len(ai_devices(second)) == 1
device_path = DEVICES + "/" + original_devices[0]
request(device_path, method="DELETE", auth=second, expect=400)
request(TIMELINE, token=selected_access)
request(device_path, method="DELETE", auth=first)
assert ai_devices(first) == []
assert_invalid_token(default_access)
assert_invalid_token(selected_access)
request(TIMELINE, token=other_access)
_, records = request("/api/logs", auth=first)
assert len(records) == 2

replacement = approve(first, client_id)
replacement_devices = ai_devices(first)
assert len(replacement_devices) == 1 and replacement_devices != original_devices
request(TIMELINE, token=replacement)
print("PASS ChatGPT filter authorization, consent, expiry, reconnection, revocation and account isolation")
