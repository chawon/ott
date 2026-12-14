"""Exercise story ticket HTTP contracts against a disposable loopback API."""

import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
import json
import os
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener
from uuid import uuid4


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--base-url", default="http://127.0.0.1:18080")
args = parser.parse_args()
base = urlsplit(args.base_url)
assert base.scheme == "http" and base.hostname in {"127.0.0.1", "localhost", "::1"}
http = build_opener(ProxyHandler({}), NoRedirect())
TICKETS = "/api/story-tickets"


def request(path, *, method="GET", auth=None, key=None, body=None, expect=200, extra_headers=None):
    headers = {"Accept": "application/json", "User-Agent": "ottline-story-ticket-verifier"}
    if auth:
        headers.update({"X-User-Id": auth["userId"], "X-Device-Id": auth["deviceId"]})
    if key:
        headers["Idempotency-Key"] = str(key)
    headers.update(extra_headers or {})
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    try:
        response = http.open(Request(args.base_url.rstrip("/") + path, data, headers, method=method),
                             timeout=15)
    except HTTPError as error:
        response = error
    with response:
        label = TICKETS if path.startswith(TICKETS) else urlsplit(path).path
        expected = expect if isinstance(expect, tuple) else (expect,)
        assert response.status in expected, (method, label, expect, response.status)
        raw = response.read()
        if path.startswith(TICKETS):
            assert response.headers.get("Cache-Control") == "no-store"
            assert response.headers.get("Referrer-Policy") == "no-referrer"
            assert response.headers.get("X-Robots-Tag") == "noindex, nofollow"
        return response.headers, json.loads(raw) if raw else None, response.status


def register():
    return request("/api/auth/register", method="POST", body={})[1]


def story(auth, name, **fields):
    fields = {"titleName": name, "titleType": "movie", "status": "DONE", **fields}
    return request("/api/logs", method="POST", auth=auth, body=fields)[1]


def issue(auth, log, key, *, options=None, expect=201):
    body = {"logId": log["id"], "sourceUpdatedAt": log["updatedAt"]}
    if options is not None:
        body["options"] = options
    return request(TICKETS, method="POST", auth=auth, key=key, body=body, expect=expect)[1]


def public_view(code, *, preview=False, expect=200):
    return request(TICKETS + "/" + code + ("?view=preview" if preview else ""), expect=expect)[1]


def owned(auth, **params):
    path = TICKETS + ("?" + urlencode(params) if params else "")
    return request(path, auth=auth)[1]


owner = register()
original = story(owner, "Synthetic story ticket", rating=4.5, note="Synthetic private note",
                 place="HOME", occasion="ALONE", ott="Netflix", watchedAt="2026-12-13T16:30:00Z")
first_key = uuid4()
created = issue(owner, original, first_key)
assert set(created) == {"code", "ticket"}
public = public_view(created["code"])
assert public == created["ticket"]
assert public == {
    "title": {"name": "Synthetic story ticket", "type": "movie"},
    "status": "DONE", "watchedOn": "2026-12-14", "ott": "Netflix", "rating": 5,
}
print("PASS publish from a server revision, default disclosure, and anonymous public lookup")

other = register()
paired = request("/api/auth/pair", method="POST", body={"code": owner["pairingCode"]})[1]
request("/api/auth/profile", method="PATCH", auth=owner,
        body={"nickname": "Synthetic nickname", "personaKey": "cinema_keeper"})
assert issue(None, original, uuid4(), expect=401) == {"error": "active_device_required"}
assert issue(owner, original, None, expect=400) == {"error": "invalid_request"}
assert issue(other, original, uuid4(), expect=404) == {"error": "record_unavailable"}
assert issue(owner, {**original, "id": str(uuid4())}, uuid4(), expect=404) == {"error": "record_unavailable"}
wishlist = story(owner, "Synthetic wishlist", status="WISHLIST")
assert issue(owner, wishlist, uuid4(), expect=409) == {"error": "record_not_shareable"}
removed = story(owner, "Synthetic deleted source")
deleted_at = (datetime.now(timezone.utc) + timedelta(seconds=5)).isoformat()
gone = request("/api/sync/push", method="POST", auth=owner, body={
    "changes": {"logs": [{"id": removed["id"], "op": "delete", "updatedAt": deleted_at}]},
})[1]
assert gone == {"accepted": [removed["id"]], "rejected": []}
assert issue(owner, removed, uuid4(), expect=404) == {"error": "record_unavailable"}

assert issue(paired, original, first_key, options={"includeRating": True, "includeNote": False},
             expect=200) == created
assert issue(owner, original, first_key, options={"includeNote": True}, expect=409) == {
    "error": "idempotency_conflict",
}

note_only = issue(owner, original, uuid4(), options={"includeNote": True, "includeRating": False})
assert public_view(note_only["code"]) == {
    **{key: value for key, value in public.items() if key != "rating"}, "note": "Synthetic private note",
}
profile_only = issue(owner, original, uuid4(), options={"includeProfile": True})
assert public_view(profile_only["code"]) == {
    **public, "nickname": "Synthetic nickname", "personaKey": "cinema_keeper",
}
place_only = issue(owner, original, uuid4(), options={"includePlace": True})
assert public_view(place_only["code"]) == {**public, "place": "HOME"}
occasion_only = issue(owner, original, uuid4(), options={"includeOccasion": True})
assert public_view(occasion_only["code"]) == {**public, "occasion": "ALONE"}
all_options = {
    "includeNote": True, "includeProfile": True, "includePlace": True, "includeOccasion": True,
}
all_key = uuid4()
both = issue(owner, original, all_key, options=all_options)
assert public_view(both["code"], preview=True) == {
    "title": public["title"], "status": "DONE", "ott": "Netflix",
}
print("PASS inactive and other-account rejection, wishlist and missing source, retry and independent disclosures")

book = story(owner, "Synthetic reading", titleType="book", status="IN_PROGRESS",
             provider="GOOGLE_BOOKS", providerId="STORY248Fxt1", author="Synthetic author",
             publisher="Synthetic publisher", isbn13="9780306406157", year=2026, rating=3.0,
             posterUrl="https://books.google.com/books/content?id=STORY248Fxt1&token=synthetic-private",
             ott="Synthetic private platform")
book_ticket = issue(owner, book, uuid4())
assert book_ticket["ticket"]["status"] == "IN_PROGRESS"
assert book_ticket["ticket"]["rating"] == 3
assert book_ticket["ticket"]["title"] == {
    "name": "Synthetic reading", "type": "book", "year": 2026, "provider": "GOOGLE_BOOKS",
    "providerId": "STORY248Fxt1", "author": "Synthetic author", "publisher": "Synthetic publisher",
    "isbn13": "9780306406157",
    "posterUrl": "https://books.google.com/books/content?id=STORY248Fxt1&printsec=frontcover&img=1&zoom=1",
}
book_preview = public_view(book_ticket["code"], preview=True)
assert set(book_preview) == {"title", "status"}
assert set(book_preview["title"]) == {"name", "type", "year", "posterUrl"}
unknown_catalog = story(owner, "Synthetic private catalog fields", titleType="book",
                        provider="GOOGLE_BOOKS", providerId=str(uuid4()),
                        posterUrl="https://example.invalid/private-cover")
assert issue(owner, unknown_catalog, uuid4())["ticket"]["title"] == {
    "name": "Synthetic private catalog fields", "type": "book",
}


def kakao_thumbnail(filename, host="search7.kakaocdn.net", path="/thumb/R120x174.q85/"):
    return f"https://{host}{path}?" + urlencode({"fname": filename})


cover_owner = register()
kakao_original = "https://t1.daumcdn.net/lbook/image/842001"
version_query = "?timestamp=20261214070000"
cover_cases = [
    (kakao_thumbnail(kakao_original.replace("https:", "http:") + version_query + "&token=fake#private"),
     kakao_original + version_query),
    (kakao_thumbnail(kakao_original + "?timestamp=invalid&token=fake", path="/thumb/R120x174"), kakao_original),
    (kakao_original + version_query + "&token=fake#private", kakao_original + version_query),
    (kakao_thumbnail(kakao_original, host="search7.kakaocdn.net.example.invalid"), None),
    (kakao_thumbnail(kakao_original, path="/other/R120x174/"), None),
    (kakao_thumbnail(kakao_original, host="search7.kakaocdn.net:8443"), None),
    (kakao_thumbnail(kakao_original.replace("t1.daumcdn.net", "example.invalid")), None),
    (kakao_thumbnail(kakao_original.replace("t1.daumcdn.net", "synthetic@t1.daumcdn.net")), None),
    (kakao_thumbnail(kakao_original + "/other"), None),
    ("https://search7.kakaocdn.net/thumb/R120x174.q85/?other=not-a-cover", None),
]
stored_covers = {}
for index, (source, expected) in enumerate(cover_cases, 1):
    source_log = story(cover_owner, f"Synthetic Kakao cover {index}", titleType="book",
                       provider="KAKAO", providerId=str(uuid4()), posterUrl=source)
    stored_covers[source_log["id"]] = source
    published = issue(cover_owner, source_log, uuid4())
    code = published["code"]
    actual = tuple(view["title"].get("posterUrl") for view in (
        published["ticket"], public_view(code), public_view(code, preview=True),
    ))
    assert actual == (expected,) * 3, (index, expected, actual)
assert {log["id"]: log["title"]["posterUrl"] for log in request("/api/logs", auth=cover_owner)[1]} == stored_covers
print("PASS Kakao thumbnail extraction and validation in ticket, public lookup, and preview with stored covers intact")

history_path = "/api/logs/" + original["id"] + "/history"
log_path = "/api/logs/" + original["id"]
changed = request(log_path, method="PATCH", auth=paired, body={"note": "Synthetic correction", "rating": 1.0})[1]
assert changed["id"] == original["id"]
assert issue(owner, original, uuid4(), expect=409) == {"error": "record_changed"}
assert issue(owner, original, first_key, expect=200) == created
reissued = issue(owner, changed, uuid4(), options={"includeNote": True})
assert reissued["code"] != created["code"] and public_view(created["code"]) == public
assert reissued["ticket"]["note"] == "Synthetic correction" and reissued["ticket"]["rating"] == 1
history = request(history_path, auth=owner)[1]

first_page = owned(paired, logId=original["id"], limit=1)
assert first_page["items"][0]["code"] == reissued["code"]
assert first_page["nextCursor"] == reissued["code"]
later_page = owned(owner, logId=original["id"], cursor=first_page["nextCursor"])
assert {item["code"] for item in later_page["items"]} == {
    created["code"], note_only["code"], profile_only["code"], place_only["code"], occasion_only["code"], both["code"],
}
assert later_page["nextCursor"] is None
assert owned(other, logId=original["id"]) == {"items": [], "nextCursor": None}
print("PASS reading metadata, safe preview, immutable snapshots, fresh reissue, and owner recovery")

closed_path = TICKETS + "/" + both["code"]
assert request(closed_path, method="DELETE", auth=other, expect=404)[1] == {"error": "ticket_unavailable"}
assert public_view(both["code"]) == both["ticket"]
for _ in range(2):
    request(closed_path, method="DELETE", auth=paired, expect=204)
for preview in (False, True):
    assert public_view(both["code"], preview=preview, expect=410) == {"error": "ticket_unavailable"}
assert issue(owner, original, all_key, options=all_options, expect=410) == {"error": "ticket_unavailable"}
assert request(history_path, auth=owner)[1] == history
assert any(log["id"] == original["id"] for log in request("/api/logs", auth=owner)[1])
assert both["code"] not in {item["code"] for item in owned(owner)["items"]}

request("/api/auth/devices/" + paired["deviceId"], method="DELETE", auth=owner)
assert request(TICKETS, auth=paired, expect=401)[1] == {"error": "active_device_required"}
assert public_view(created["code"]) == public
assert request("/api/logs", auth=owner)[1]

other_log = story(other, "Synthetic other timeline")
other_ticket = issue(other, other_log, uuid4())
request("/api/auth/account", method="DELETE", auth=owner)
for erased in (created, both, book_ticket, reissued):
    for preview in (False, True):
        assert public_view(erased["code"], preview=preview, expect=404) == {"error": "ticket_unavailable"}
assert public_view(other_ticket["code"]) == other_ticket["ticket"]
assert [log["id"] for log in request("/api/logs", auth=other)[1]] == [other_log["id"]]
print("PASS repeated close, owner-only close, device removal, account deletion and unrelated data preservation")

limited_owner = register()
limited_log = story(limited_owner, "Synthetic issuance rate")
shared_key = uuid4()
body = {"logId": limited_log["id"], "sourceUpdatedAt": limited_log["updatedAt"]}
with ThreadPoolExecutor(max_workers=4) as parallel:
    retries = list(parallel.map(lambda _: request(TICKETS, method="POST", auth=limited_owner, key=shared_key,
                                                body=body, expect=(200, 201)), range(4)))
assert sorted(result[2] for result in retries) == [200, 200, 200, 201]
assert len({result[1]["code"] for result in retries}) == 1
for _ in range(9):
    issue(limited_owner, limited_log, uuid4())
headers, error, _ = request(TICKETS, method="POST", auth=limited_owner, key=uuid4(), body=body, expect=429)
assert error == {"error": "issue_rate_limited"} and headers["Retry-After"] == "60"
assert issue(limited_owner, limited_log, shared_key, expect=200) == retries[0][1]
print("PASS concurrent replay and per-account issuance rate limit")

token = os.environ.get("STORY_TICKET_TEST_ADMIN_TOKEN")
if token:
    admin = {"X-Admin-Token": token}
    acquisition = "/internal/admin/analytics/acquisition?days=7"
    before = request(acquisition, extra_headers=admin)[1]
    code = other_ticket["code"]
    party = str(uuid4())
    client = str(uuid4())
    extra = {"X-Client-Id": client, "X-Device-Id": other["deviceId"]}

    def send_event(name, properties, session):
        event_id = str(uuid4())
        stamp = datetime.now(timezone.utc) - timedelta(seconds=2)
        body = {
            "eventId": event_id, "eventName": name, "platform": "web", "sessionId": session,
            "clientVersion": "web", "occurredAt": stamp.isoformat(), "properties": properties,
        }
        assert request("/api/nalytic/events", method="POST", auth=other, body=body, extra_headers=extra)[1]["accepted"]
        return event_id

    def event(name, properties, session=party):
        event_id = send_event(name, properties, session)
        raw_path = "/internal/admin/analytics/events?" + urlencode({"eventName": name, "limit": 50})
        row = next(entry for entry in request(raw_path, extra_headers=admin)[1] if entry["eventId"] == event_id)
        assert row.get("userId") is None
        assert code not in row["properties"] and code not in row["sessionId"]
        return json.loads(row["properties"])

    external_referrer = "https://community.example/t/synthetic-article"
    external_event = str(uuid4())
    assert request("/api/nalytic/events", method="POST", auth=other, extra_headers=extra, body={
        "eventId": external_event, "eventName": "public_page_view", "platform": "web", "sessionId": str(uuid4()),
        "properties": {"referrer": external_referrer},
    })[1]["accepted"]
    events_path = "/internal/admin/analytics/events?eventName=public_page_view&limit=50"
    normal_row = next(entry for entry in request(events_path, extra_headers=admin)[1]
                      if entry["eventId"] == external_event)
    assert normal_row["userId"] == other["userId"]
    assert json.loads(normal_row["properties"]) == {"referrer": external_referrer}
    assert event("public_page_view", {"referrer": "https://ottline.app/en/t/" + code}) == {}

    private = {
        "ticketCode": code, "ticketUrl": "https://synthetic.example/t/" + code,
        "nickname": "Synthetic private", "note": "Synthetic note", "userId": other["userId"],
        "deviceId": other["deviceId"], "referrer": "https://synthetic.example/t/" + code,
    }
    open_properties = {"landingPath": "/en/t/" + code + "?secret=synthetic", "locale": "en", **private}
    assert event("app_open", open_properties, session=str(uuid4())) == {
        "landingPath": "/en/t/[ticket]", "locale": "en",
    }
    assert event("app_open", {"landingPath": "/ko/t/" + code, "locale": "ko"}, session=str(uuid4())) == {
        "landingPath": "/t/[ticket]", "locale": "ko",
    }
    assert event("story_ticket_share_sheet_open", {"viewerRole": "sender_self", **private}) == {
        "viewerRole": "sender_self",
    }
    recipient_view = {"landingPath": "/en/t/[ticket]", "viewerRole": "recipient", "titleType": "movie"}
    for _ in range(2):
        assert event("story_ticket_open", recipient_view) == recipient_view
    sender_view = {**recipient_view, "viewerRole": "sender_self"}
    assert event("story_ticket_open", sender_view, session=str(uuid4())) == sender_view
    assert event("story_ticket_watch_click", {"actionType": "platform_search", "titleType": "movie", **private}) == {
        "actionType": "platform_search", "titleType": "movie",
    }
    assert event("first_log_create", {
        "entryPoint": "story_ticket", "isFirstLog": True, "status": "WISHLIST", **private,
    }) == {"entryPoint": "story_ticket", "isFirstLog": True, "status": "WISHLIST"}
    after = request(acquisition, extra_headers=admin)[1]

    def count(report, dimension, value, metric="sessions"):
        return next((row[metric] for row in report[dimension] if row["key"] == value), 0)

    assert count(after, "bySource", "story_ticket") == count(before, "bySource", "story_ticket") + 3
    assert count(after, "bySource", "story_ticket", "firstLogSessions") == (
        count(before, "bySource", "story_ticket", "firstLogSessions") + 1
    )
    assert after["orphanConversionSessions"] == before["orphanConversionSessions"]
    for path, added in (("/t/[ticket]", 1), ("/en/t/[ticket]", 2)):
        assert count(after, "byLandingPath", path) == count(before, "byLandingPath", path) + added
    for locale, added in (("ko", 1), ("en", 2)):
        assert count(after, "byLocale", locale) == count(before, "byLocale", locale) + added
    print("PASS masked acquisition, unique visible recipient sessions, and first-log conversion without app_open")

    def save_ticket(session, view, *, first=False):
        properties = {**view, "entryPoint": "story_ticket", "status": "WISHLIST", "isFirstLog": first}
        send_event("log_create", properties, session)
        if first:
            send_event("first_log_create", properties, session)

    def added_metrics(before, after, dimension, value):
        return tuple(count(after, dimension, value, metric) - count(before, dimension, value, metric)
                     for metric in ("sessions", "engagedSessions", "logCreateSessions", "firstLogSessions"))

    replay, watch, cancel, first_save, existing_save = [str(uuid4()) for _ in range(5)]
    for session in (replay, replay, watch, cancel, first_save, existing_save):
        send_event("story_ticket_open", recipient_view, session)
    for session in (watch, first_save):
        send_event("story_ticket_watch_click", {**recipient_view, "actionType": "direct_detail"}, session)
    for session in (cancel, first_save, existing_save):
        send_event("story_ticket_draft_open", {**recipient_view, "status": "WISHLIST"}, session)
    save_ticket(first_save, recipient_view, first=True)
    save_ticket(first_save, recipient_view, first=True)
    save_ticket(existing_save, recipient_view)
    recipient_report = request(acquisition, extra_headers=admin)[1]
    assert added_metrics(after, recipient_report, "bySource", "story_ticket") == (5, 2, 2, 1)
    assert recipient_report["orphanConversionSessions"] == after["orphanConversionSessions"]
    print("PASS five recipient sessions, two saves, one first save, and no new orphans")

    sender_only, campaign_session = str(uuid4()), str(uuid4())
    other_ticket_view = {**sender_view, "landingPath": "/t/[ticket]"}
    campaign = "synthetic-ticket-regression"
    send_event("app_open", {
        "landingPath": "/en/guide", "utmSource": "chatgpt.com", "utmMedium": "referral", "utmCampaign": campaign,
    }, campaign_session)
    send_event("story_ticket_open", recipient_view, campaign_session)
    for session in (sender_only, cancel, first_save, campaign_session):
        send_event("story_ticket_open", other_ticket_view, session)
        save_ticket(session, other_ticket_view, first=True)
    mixed_report = request(acquisition, extra_headers=admin)[1]
    mixed_delta = (
        added_metrics(recipient_report, mixed_report, "bySource", "story_ticket"),
        added_metrics(recipient_report, mixed_report, "byCampaign", campaign),
        mixed_report["orphanConversionSessions"] - recipient_report["orphanConversionSessions"],
    )
    assert mixed_delta == ((0, 0, 0, 0), (1, 0, 0, 0), 0), (
        "sender saves changed ticket metrics, campaign metrics, or orphan sessions", mixed_delta,
    )
    print("PASS sender-only and mixed-session ticket saves do not inflate acquisition or orphan conversions")

    regular_save = {"landingPath": "/en/guide", "entryPoint": "quick_log"}
    send_event("log_create", regular_save, campaign_session)
    send_event("first_log_create", regular_save, campaign_session)
    send_event("log_create", regular_save, str(uuid4()))
    regular_report = request(acquisition, extra_headers=admin)[1]
    assert added_metrics(mixed_report, regular_report, "byCampaign", campaign) == (0, 1, 1, 1)
    assert added_metrics(recipient_report, regular_report, "bySource", "chatgpt") == (1, 1, 1, 1)
    assert added_metrics(recipient_report, regular_report, "bySource", "story_ticket") == (0, 0, 0, 0)
    assert regular_report["orphanConversionSessions"] == mixed_report["orphanConversionSessions"] + 1
    print("PASS ordinary app_open, saves, orphan conversion, and existing campaign attribution")
