"""Verify the monthly calendar and recall against a disposable PostgreSQL-backed API."""

import argparse
import calendar
from concurrent.futures import ThreadPoolExecutor
from datetime import date, datetime, time, timedelta, timezone
import json
import os
from threading import Barrier
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import ProxyHandler, Request, build_opener
from uuid import uuid4
from zoneinfo import ZoneInfo


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--base-url", required=True)
args = parser.parse_args()
base = urlsplit(args.base_url)
assert base.scheme == "http" and base.hostname == "127.0.0.1"
MONTH = "/api/logs/calendar/month"
RECALL = "/api/logs/calendar/recall"
EVENTS = "/api/nalytic/events"
ADMIN = "/internal/admin/analytics"
SEOUL = "Asia/Seoul"
LA = "America/Los_Angeles"


def request(path, *, method="GET", auth=None, body=None, extra=None, expect=200):
    headers = {"Accept": "application/json", "User-Agent": "calendar-contract-verifier", **(extra or {})}
    if auth:
        headers.update({"X-User-Id": auth["userId"], "X-Device-Id": auth["deviceId"]})
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    try:
        response = build_opener(ProxyHandler({})).open(
            Request(args.base_url.rstrip("/") + path, data, headers, method=method), timeout=20,
        )
    except HTTPError as error:
        response = error
    with response:
        allowed = (expect,) if isinstance(expect, int) else expect
        assert response.status in allowed, (method, urlsplit(path).path, allowed, response.status)
        data = response.read()
        if path.startswith("/api/logs/calendar/"):
            assert "no-store" in response.headers.get("Cache-Control", "")
        return response.status, json.loads(data) if data else None, len(data)


def register():
    return request("/api/auth/register", method="POST", body={})[1]


def seed(account, specs):
    edits = datetime.now(timezone.utc).isoformat()
    titles, logs = [], []
    for spec in specs:
        title_id, log_id = str(uuid4()), str(uuid4())
        fields = dict(spec)
        kind = fields.pop("type", "movie")
        name = fields.pop("name", "Synthetic calendar title")
        titles.append({"id": title_id, "updatedAt": edits, "op": "upsert", "payload": {"name": name, "type": kind}})
        logs.append({"id": log_id, "updatedAt": edits, "op": "upsert",
                     "payload": {"titleId": title_id, "status": "DONE", **fields}})
    actual = request("/api/sync/push", method="POST", auth=account, body={"changes": {
        "titles": titles, "logs": logs,
    }})[1]
    assert actual["rejected"] == []
    assert {item["id"] for item in logs} <= set(actual["accepted"])
    return [item["id"] for item in logs]


def month(account, selected="2025-11", zone=SEOUL, *, expect=200, **filters):
    return request(MONTH + "?" + urlencode({"month": selected, "timeZone": zone, **filters}), auth=account, expect=expect)


def collect(account, selected="2025-11", zone=SEOUL, **filters):
    collected, calls, byte_count = [], 0, 0
    cursor = None
    as_of = None
    for _ in range(12):
        if cursor is not None:
            filters["cursor"] = cursor
        _, page, size = month(account, selected, zone, **filters)
        if as_of is None:
            as_of = page["asOf"]
        assert page["asOf"] == as_of
        collected.extend(page["items"])
        calls += 1
        byte_count += size
        cursor = page["nextCursor"]
        assert bool(cursor) != page["complete"]
        if page["complete"]:
            return collected, calls, byte_count
    raise AssertionError("Calendar did not complete")


def ids(records):
    return [row["id"] for row in records]


def instant(value):
    return datetime.fromisoformat(value)


volume = register()
record_ids = []
tied = "2025-11-15T04:11:22.123456Z"
seed(volume, [{"watchedAt": "2026-12-01T12:00:00Z"} for _ in range(51)])
for target in (0, 1, 50, 51, 100, 101):
    if len(record_ids) < target:
        record_ids.extend(seed(volume, [{"watchedAt": tied} for _ in range(target - len(record_ids))]))
    for limit in (50, 100):
        found, calls, size = collect(volume, limit=limit)
        assert ids(found) == sorted(record_ids, reverse=True)
        assert all(instant(row["watchedAt"]) == instant(tied) for row in found)
        assert calls == max(1, (target + limit - 1) // limit)
        if target == 101:
            print(f"PASS historical month, {target} rows at the same time, limit {limit}, {calls} calls, {size} response bytes")
print("PASS complete page boundaries 0, 1, 50, 51, 100 and 101")

_, first, _ = month(volume, limit=1)
second_account = register()
assert month(second_account, cursor=first["nextCursor"], expect=400)[1] == {"error": "cursor_scope_mismatch"}
for selected, zone, filters in (
    ("2025-12", SEOUL, {}), ("2025-11", LA, {}),
    ("2025-11", SEOUL, {"contentType": "video"}), ("2025-11", SEOUL, {"includeWishlist": "true"}),
):
    assert month(volume, selected, zone, cursor=first["nextCursor"], expect=400, **filters)[1] == {
        "error": "cursor_scope_mismatch",
    }
for invalid in ({"month": "2026-13"}, {"timeZone": "+09:00"}, {"timeZone": "Mars/Base"},
                {"limit": 101}, {"limit": "text"}, {"contentType": "series"}, {"includeWishlist": "yes"}):
    query = {"month": "2025-11", "timeZone": SEOUL, **invalid}
    assert request(MONTH + "?" + urlencode(query), auth=volume, expect=400)[1] == {"error": "invalid_calendar_request"}
assert month(volume, cursor="invalid", expect=400)[1] == {"error": "invalid_cursor"}
assert month(None, expect=401)[1] == {"error": "invalid_device"}
assert month({**volume, "deviceId": second_account["deviceId"]}, expect=401)[1] == {"error": "invalid_device"}
seed(second_account, [{"watchedAt": tied}])
assert month(volume, cursor=first["nextCursor"], limit=100)[1]["complete"]
print("PASS account, month, timezone and filter cursor binding with unrelated-account write isolation")

boundary = register()
moments = [
    "2026-10-31T14:59:59.999999Z", "2026-10-31T15:00:00Z",
    "2026-11-01T06:59:59.999999Z", "2026-11-01T07:00:00Z",
    "2026-11-01T08:30:00Z", "2026-11-01T09:30:00Z",
    "2026-11-30T14:59:59.999999Z", "2026-11-30T15:00:00Z",
    "2026-12-01T07:59:59.999999Z", "2026-12-01T08:00:00Z",
]
boundary_ids = seed(boundary, [{"watchedAt": value} for value in moments])
for zone, expected_from, expected_to, visible in (
    (SEOUL, moments[1], moments[7], boundary_ids[1:7]),
    (LA, moments[3], moments[9], boundary_ids[3:9]),
):
    _, page, _ = month(boundary, "2026-11", zone)
    assert instant(page["from"]) == instant(expected_from) and instant(page["to"]) == instant(expected_to)
    assert ids(page["items"]) == visible[::-1] and page["complete"]

filtered = register()
film, book, wish = seed(filtered, [
    {"watchedAt": tied, "name": "Synthetic completed film"},
    {"watchedAt": tied, "type": "book", "status": "IN_PROGRESS"},
    {"watchedAt": tied, "status": "WISHLIST"},
])
assert set(ids(collect(filtered)[0])) == {film, book}
assert set(ids(collect(filtered, includeWishlist="true")[0])) == {film, book, wish}
assert ids(collect(filtered, contentType="video")[0]) == [film]
assert ids(collect(filtered, contentType="book")[0]) == [book]
print("PASS Seoul and LA half-open month boundaries, DST and media/wishlist modes")

moving = register()
paired = request("/api/auth/pair", method="POST", body={"code": moving["pairingCode"]})[1]
moved, staying, november_first, november_second = seed(moving, [
    {"watchedAt": "2026-12-01T12:00:00Z"},
    {"watchedAt": "2026-12-20T12:00:00Z"},
    {"watchedAt": "2026-11-02T12:00:00Z"},
    {"watchedAt": "2026-11-20T12:00:00Z"},
])
december = month(moving, "2026-12", limit=1)[1]
november = month(moving, "2026-11", limit=1)[1]
gate = Barrier(2)


def move():
    gate.wait(timeout=10)
    request(f"/api/logs/{moved}", method="PATCH", auth=paired, body={"watchedAt": "2026-11-30T06:00:00Z"})


def overlapping_read():
    gate.wait(timeout=10)
    return month(moving, "2026-12", cursor=december["nextCursor"], limit=1, expect=(200, 409))


with ThreadPoolExecutor(max_workers=2) as parallel:
    writing = parallel.submit(move)
    reading = parallel.submit(overlapping_read)
    status, overlap, _ = reading.result()
    writing.result()
assert (status == 200 and ids(overlap["items"]) == [moved]) or (
    status == 409 and overlap == {"error": "cursor_stale"}
)
for selected, prior in (("2026-11", november), ("2026-12", december)):
    assert month(moving, selected, cursor=prior["nextCursor"], expect=409)[1] == {"error": "cursor_stale"}
assert ids(collect(moving, "2026-11")[0]) == [moved, november_second, november_first]
assert ids(collect(moving, "2026-12")[0]) == [staying]

start_pull = request("/api/sync/pull", auth=moving)[1]
before_edit = month(moving, "2026-11", limit=1)[1]
request(f"/api/logs/{november_first}", method="PATCH", auth=paired, body={"status": "WISHLIST"})
assert month(moving, "2026-11", cursor=before_edit["nextCursor"], expect=409)[1] == {"error": "cursor_stale"}
before_delete = month(moving, "2026-11", limit=1)[1]
delete = {"id": november_second, "op": "delete", "updatedAt": (datetime.now(timezone.utc) + timedelta(seconds=2)).isoformat()}
assert request("/api/sync/push", method="POST", auth=paired, body={"changes": {"logs": [delete]}})[1] == {
    "accepted": [november_second], "rejected": [],
}
assert month(moving, "2026-11", cursor=before_delete["nextCursor"], expect=409)[1] == {"error": "cursor_stale"}
assert ids(collect(moving, "2026-11")[0]) == [moved]
assert ids(collect(moving, "2026-11", includeWishlist="true")[0]) == [moved, november_first]
legacy = request("/api/logs/page?limit=50", auth=moving)[1]
assert set(ids(legacy["items"])) == {moved, staying, november_first} and legacy["nextCursor"] is None
pull = request("/api/sync/pull?" + urlencode({"since": start_pull["serverTime"]}), auth=moving)[1]
tombstone = next(row for row in pull["changes"]["logs"] if row["id"] == november_second)
assert tombstone["deletedAt"] is not None
request("/api/auth/devices/" + paired["deviceId"], method="DELETE", auth=moving)
assert month(paired, expect=401)[1] == {"error": "invalid_device"}
assert request(RECALL + "?timeZone=Asia%2FSeoul", auth=paired, expect=401)[1] == {"error": "invalid_device"}
print("PASS overlapping page and other-device edit, both moved months, status/deletion invalidation, unlink and legacy sync")


def recall(account):
    return request(RECALL + "?" + urlencode({"timeZone": SEOUL}), auth=account)[1]


def months_ago(day, count):
    index = day.year * 12 + day.month - 1 - count
    year, month_index = divmod(index, 12)
    month_number = month_index + 1
    return date(year, month_number, min(day.day, calendar.monthrange(year, month_number)[1]))


def noon(day):
    return datetime.combine(day, time(12), ZoneInfo(SEOUL)).isoformat()


def candidate(account, window, expected):
    result = recall(account)
    assert result["eligibility"] == "eligible" and result["policyVersion"] == "v1"
    assert result["candidate"]["window"] == window and result["candidate"]["record"]["id"] == expected
    return result


remember = register()
empty = recall(remember)
today = date.fromisoformat(empty["localDate"])
assert empty["eligibility"] == "ineligible" and empty["candidate"] is None
assert empty["weekStart"] == (today - timedelta(days=today.weekday())).isoformat()
year = months_ago(today, 12)
half = months_ago(today, 6)
recent = months_ago(today, 1)
seed(remember, [{"watchedAt": noon(today)}, {"watchedAt": noon(year), "status": "IN_PROGRESS"},
                {"watchedAt": noon(year), "status": "WISHLIST"},
                {"watchedAt": noon(year + timedelta(days=4)), "note": "outside the window"}])
assert recall(remember)["candidate"] is None
[recent_id] = seed(remember, [{"watchedAt": noon(recent + timedelta(days=2)), "note": "a more recent memory"}])
candidate(remember, "month", recent_id)
[half_id] = seed(remember, [{"watchedAt": noon(half - timedelta(days=3))}])
candidate(remember, "six_months", half_id)
assert recall(second_account)["eligibility"] == "ineligible"
with_note, with_context, blank_note = seed(remember, [
    {"watchedAt": noon(year - timedelta(days=3)), "note": "Remembered scene"},
    {"watchedAt": noon(year - timedelta(days=3)), "place": "HOME"},
    {"watchedAt": noon(year + timedelta(days=3)), "note": " \t "},
])
eligible = candidate(remember, "year", max(with_note, with_context))
assert eligible["candidate"]["record"]["id"] != blank_note
print("PASS recall window priority, inclusive local days, actual context, stable ID tie, scope and no-candidate state")

admin_header = {"X-Admin-Token": os.environ["CALENDAR_TEST_ADMIN_TOKEN"]}
before = request(ADMIN + "/calendar", extra=admin_header)[1]
end = instant(before["to"])
fixture_time = end - timedelta(hours=1)


def event(account, name, properties, *, event_id=None, at=fixture_time, client=None, expect=200,
          platform="web", client_platform=None, session_id=None):
    body = {
        "eventId": event_id or str(uuid4()), "eventName": name, "platform": platform,
        "sessionId": session_id or str(uuid4()), "occurredAt": at.isoformat(), "properties": properties,
    }
    headers = {"X-Client-Id": client} if client else {}
    if client_platform:
        headers["X-Client-Platform"] = client_platform
    return request(EVENTS, method="POST", auth=account, extra=headers, body=body, expect=expect)[1]


def evaluation(account, state, evaluation_id=None, **fields):
    properties = {"evaluationId": evaluation_id or str(uuid4()), "policyVersion": "v1",
                  "eligibility": state, "source": "unknown" if state == "unknown" else "server",
                  "complete": state != "unknown", **fields.pop("properties", {})}
    return event(account, "recall_eligibility", properties, **fields)


evaluation_id = eligible["evaluationId"]
action_id = str(uuid4())
client_id = str(uuid4())
private = {"note": "private memo", "title": "private title", "watchedAt": tied,
           "recordId": with_note, "deviceId": remember["deviceId"], "userId": remember["userId"]}
assert evaluation(remember, "eligible", evaluation_id, event_id=action_id, client=client_id, properties=private)["accepted"]
assert not evaluation(remember, "eligible", evaluation_id, event_id=action_id, client=client_id)["accepted"]
evaluation(None, "unknown", client=client_id)
scope = {"evaluationId": evaluation_id, "policyVersion": "v1"}
for name in ("calendar_entry_impression", "calendar_open", "calendar_month_change", "calendar_day_select",
             "recall_impression", "recall_detail_open"):
    event(remember, name, scope if name.startswith("recall_") else private)
evaluation(volume, "eligible", at=instant(before["from"]))
event(volume, "recall_detail_open", scope)
evaluation(second_account, "unknown")
evaluation(filtered, "ineligible")
evaluation(register(), "eligible", properties={"test": True})
evaluation(register(), "eligible", at=end)
evaluation(register(), "eligible", at=instant(before["from"]) - timedelta(microseconds=1))
event(remember, "recall_eligibility", {**scope, "eligibility": "eligible", "source": "unknown", "complete": False}, expect=400)
raw = request(ADMIN + "/events?eventName=recall_eligibility", extra=admin_header)[1]
stored = next(row for row in raw if row["eventId"] == action_id)
assert json.loads(stored["properties"]) == {**scope, "eligibility": "eligible", "source": "server", "complete": True}

after = request(ADMIN + "/calendar", extra=admin_header)[1]
assert instant(after["to"]) - instant(after["from"]) == timedelta(days=28)
assert instant(after["to"]).hour == 0 and instant(after["to"]).utcoffset() == timedelta(hours=9)
for key, expected in {
    "calendarEntryActors": 1, "calendarOpenActors": 1, "calendarMonthChangeActors": 1, "calendarDaySelectActors": 1,
    "recallEligibleActors": 2, "recallIneligibleActors": 1, "recallUnknownActors": 1,
    "recallImpressionActors": 1, "recallDetailOpenActors": 1,
}.items():
    assert after[key] - before[key] == expected, (key, expected, after[key] - before[key])
print("PASS private property removal, offline event replay, 28 completed KST days and an eligible denominator including unseen cards")


def calendar_report(platform=None):
    params = {"end": end.date().isoformat()}
    if platform is not None:
        params["platform"] = platform
    return request(ADMIN + "/calendar?" + urlencode(params), extra=admin_header)[1]


def launch_calendar():
    query = urlencode({"days": 14, "end": end.date().isoformat()})
    return next(card for card in request(ADMIN + "/launches?" + query, extra=admin_header)[1]["cards"]
                if card["key"] == "calendar")


def assert_calendar_delta(before, after, **counts):
    assert (before["from"], before["to"]) == (after["from"], after["to"])
    for name, count in counts.items():
        assert after[name] - before[name] == count, (name, after[name] - before[name], count)


native_cases = {
    "android_native": ("twa", "eligible"),
    "ios_native": ("ios_native", "unknown"),
    "macos_native": ("ios_native", "ineligible"),
    "windows_native": ("pwa", "eligible"),
}
for native, (legacy, _) in native_cases.items():
    old_app = request(EVENTS, method="POST", extra={"X-Client-Platform": native}, body={
        "eventName": "app_open", "platform": legacy,
    })[1]
    assert old_app["accepted"] and old_app["eventId"] and old_app["occurredAt"]
    if native != "ios_native":
        request(EVENTS, method="POST", body={"eventName": "app_open", "platform": native}, expect=400)
print("PASS existing Android, iPhone, Mac and Windows general analytics payloads")

shared_account = register()
shared_client = str(uuid4())
evaluation(None, "eligible", client=shared_client)
evaluation(shared_account, "eligible")
web_control = calendar_report()
legacy_web_control = request(ADMIN + "/calendar", extra=admin_header)[1]
launch_calendar_control = launch_calendar()
assert_calendar_delta(after, web_control, recallEligibleActors=2)
assert launch_calendar_control["days"] == 28

shared_evaluation = str(uuid4())
native_scope = {"evaluationId": shared_evaluation, "policyVersion": "v1"}
forbidden = {**private, "clientId": shared_client, "month": "2025-11", "place": "private place",
             "occasion": "private context", "url": "https://example.invalid/private"}
navigate = ("calendar_entry_impression", "calendar_open", "calendar_month_change", "calendar_day_select")
for platform, (_, state) in native_cases.items():
    native_before = calendar_report(platform)
    transport = {"platform": platform, "client_platform": platform}
    for name in navigate:
        assert event(shared_account, name, forbidden, **transport)["accepted"]

    retry = {"event_id": str(uuid4()), "session_id": str(uuid4()), "at": instant(native_before["from"])}
    sent = evaluation(shared_account, state, shared_evaluation, client=shared_client, properties=forbidden,
                      **retry, **transport)
    replayed = evaluation(shared_account, state, shared_evaluation, client=shared_client, properties=forbidden,
                          **retry, **transport)
    assert sent["eventId"] == replayed["eventId"] == retry["event_id"]
    assert instant(sent["occurredAt"]) == instant(replayed["occurredAt"]) == retry["at"]
    assert sent["accepted"] and not replayed["accepted"]
    assert evaluation(shared_account, state, shared_evaluation, **transport)["accepted"]
    for name in ("recall_impression", "recall_detail_open"):
        assert event(shared_account, name, {**native_scope, **forbidden}, **transport)["accepted"]
    evaluation(register(), "eligible", properties={"test": True}, **transport)
    evaluation(register(), "eligible", at=end, **transport)
    assert_calendar_delta(native_before, calendar_report(platform),
                          calendarEntryActors=1, calendarOpenActors=1, calendarMonthChangeActors=1, calendarDaySelectActors=1,
                          recallEligibleActors=int(state == "eligible"), recallIneligibleActors=int(state == "ineligible"),
                          recallUnknownActors=int(state == "unknown"), recallImpressionActors=int(state == "eligible"),
                          recallDetailOpenActors=int(state == "eligible"))

    events_url = ADMIN + "/events?" + urlencode({"platform": platform, "eventName": "recall_eligibility"})
    raw = request(events_url, extra=admin_header)[1]
    stored = [json.loads(row["properties"]) for row in raw if row["eventId"] == retry["event_id"]]
    assert stored == [{**native_scope, "eligibility": state, "source": "unknown" if state == "unknown" else "server",
                       "complete": state != "unknown"}]
    raw_open = request(ADMIN + "/events?" + urlencode({"platform": platform, "eventName": "calendar_open"}),
                       extra=admin_header)[1]
    assert any(json.loads(row["properties"]) == {} for row in raw_open)
    raw_detail = request(ADMIN + "/events?" + urlencode({"platform": platform, "eventName": "recall_detail_open"}),
                         extra=admin_header)[1]
    assert any(json.loads(row["properties"]) == native_scope for row in raw_detail)
assert calendar_report() == web_control
assert request(ADMIN + "/calendar", extra=admin_header)[1] == legacy_web_control
assert launch_calendar() == launch_calendar_control
print("PASS four isolated native reports and unchanged default, dated and launch Web calendar reports")

ios_before = calendar_report("ios_native")
anonymous_client = str(uuid4())
ios = {"platform": "ios_native"}
assert evaluation(None, "unknown", client=anonymous_client, **ios)["accepted"]
assert evaluation(shared_account, "unknown", **ios)["accepted"]
assert evaluation(shared_account, "eligible", client=anonymous_client, properties={"test": True}, **ios)["accepted"]
assert_calendar_delta(ios_before, calendar_report("ios_native"), recallUnknownActors=1)
print("PASS anonymous native events and QA excluded from identity resolution")

minimum_id = str(uuid4())
assert request(EVENTS, method="POST", body={
    "eventId": minimum_id, "eventName": "calendar_open", "platform": "windows_native",
    "occurredAt": fixture_time.isoformat(),
})[1]["accepted"]
raw_minimum = request(ADMIN + "/events?platform=windows_native&eventName=calendar_open", extra=admin_header)[1]
assert next(row for row in raw_minimum if row["eventId"] == minimum_id)["sessionId"] == f"anon-{minimum_id}"
windows_before = calendar_report("windows_native")
offline_id, offline_session = str(uuid4()), str(uuid4())
offline_action = {"evaluationId": offline_id, "policyVersion": "v1"}
windows = {"platform": "windows_native", "session_id": offline_session}
assert event(None, "recall_detail_open", offline_action, **windows)["accepted"]
assert_calendar_delta(windows_before, calendar_report("windows_native"), recallDetailOpenActors=0)
assert evaluation(None, "eligible", offline_id, at=fixture_time - timedelta(minutes=1), **windows)["accepted"]
assert_calendar_delta(windows_before, calendar_report("windows_native"), recallEligibleActors=1, recallDetailOpenActors=1)
print("PASS headerless minimum request and delayed offline eligibility join in the same anonymous session")

for native, (legacy, _) in native_cases.items():
    if native != legacy:
        assert event(None, "calendar_open", {}, platform=legacy, client_platform=native, expect=400)["error"] == "BAD_REQUEST"
    event(None, "calendar_open", {}, platform=native,
          client_platform="windows_native" if native != "windows_native" else "android_native", expect=400)
event(None, "calendar_open", {}, platform="desktop", expect=400)
event(None, "calendar_invalid", {}, platform="android_native", expect=400)
evaluation(None, "eligible", properties={"complete": "true"}, platform="windows_native", expect=400)
request(EVENTS, method="POST", body={"eventName": "calendar_open", "platform": "macos_native"}, expect=400)
request(ADMIN + "/calendar?platform=pwa", extra=admin_header, expect=400)
request(ADMIN + "/calendar?platform=windows_native", expect=404)
assert calendar_report() == web_control
print("PASS native platform mismatch, invalid event properties and admin access checks")

request("/api/auth/account", method="DELETE", auth=moving)
assert month(moving, expect=401)[1] == {"error": "invalid_device"}
print("PASS account deletion with calendar revisions")
