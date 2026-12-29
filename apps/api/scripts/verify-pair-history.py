"""Verify ordinary code pairing and record history on an isolated HTTP API."""

import argparse
from datetime import datetime
import json
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import ProxyHandler, Request, build_opener
from uuid import uuid4


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--base-url", required=True)
args = parser.parse_args()
base = urlsplit(args.base_url)
assert base.scheme == "http" and base.hostname == "127.0.0.1"
opener = build_opener(ProxyHandler({}))


def request(path, *, account=None, body=None, expected=200):
    headers = {"Accept": "application/json", "Content-Type": "application/json"}
    if account:
        headers.update({"X-User-Id": account["userId"], "X-Device-Id": account["deviceId"]})
    data = None if body is None else json.dumps(body).encode()
    try:
        response = opener.open(Request(args.base_url + path, data=data, headers=headers), timeout=20)
    except HTTPError as error:
        response = error
    with response:
        assert response.status == expected, (path.split("/")[1:3], response.status, expected)
        data = response.read()
        return json.loads(data) if data else None


def register():
    return request("/api/auth/register", body={})


def edit_time(second):
    return f"2025-07-13T00:00:{second:02}Z"


def log_change(log_id, second, payload, operation="upsert"):
    return {"id": log_id, "op": operation, "updatedAt": edit_time(second), "payload": payload}


def send_change(account, change, *, add_title=None, expected=200):
    titles = []
    if add_title:
        titles.append({"id": change["payload"]["titleId"], "op": "upsert", "updatedAt": change["updatedAt"],
                       "payload": {"name": "Synthetic pairing work", "type": add_title}})
    return request("/api/sync/push", account=account,
                   body={"changes": {"titles": titles, "logs": [change]}}, expected=expected)


def history(account, log_id):
    return request(f"/api/logs/{log_id}/history", account=account)


def current(account, title_id):
    records = request(f"/api/logs?titleId={title_id}", account=account)
    assert len(records) == 1, "expected one current record for the work"
    return records[0]


def version(title, side, revision):
    source = side == "source"
    return {"titleId": title, "status": "IN_PROGRESS" if source else "DONE",
            "note": f"synthetic {side} revision {revision}", "rating": 4.5 if source else 3.0,
            "spoiler": source, "ott": "Fixture source" if source else "Fixture target",
            "seasonNumber": 2 if source else 1, "episodeNumber": revision + (6 if source else 1),
            "seasonPosterUrl": f"https://example.invalid/{side}.png", "seasonYear": 2025 if source else 2024,
            "origin": "COMMENT" if source else "LOG", "place": "THEATER" if source else "HOME",
            "occasion": "FRIENDS" if source else "ALONE", "watchedAt": edit_time(23 if source else 19)}


def ordered(rows):
    return sorted(rows, key=lambda row: (datetime.fromisoformat(row["recordedAt"]), row["id"]), reverse=True)


def verify_pair(winner, source_final):
    target, source, unrelated = register(), register(), register()
    title, target_id, source_id, book, book_id = [str(uuid4()) for _ in range(5)]
    for revision, (target_time, source_time) in enumerate(zip((0, 2, 6), (1, 3, source_final))):
        target_payload = version(title, "target", revision)
        source_payload = version(title, "source", revision)
        assert send_change(target, log_change(target_id, target_time, target_payload),
                           add_title="series" if revision == 0 else None)["rejected"] == []
        assert send_change(source, log_change(source_id, source_time, source_payload))["rejected"] == []
    assert send_change(source, log_change(book_id, 1, {"titleId": book, "status": "DONE", "note": "source-only book"}),
                       add_title="book")["rejected"] == []
    before_target, before_source = history(target, target_id), history(source, source_id)
    book_history = history(source, book_id)
    assert len(before_target) == len(before_source) == 3 and len(book_history) == 1
    checkpoint = request("/api/sync/pull", account=target)["serverTime"]

    pair = {"code": target["pairingCode"], "oldUserId": source["userId"]}
    request("/api/auth/pair", body={**pair, "code": "INVALID-SYNTHETIC-CODE"}, expected=400)
    assert history(target, target_id) == before_target and history(source, source_id) == before_source
    merged = request("/api/auth/pair", body=pair)
    assert merged["userId"] == target["userId"]

    expected = ordered([{**row, "logId": target_id} for row in before_target + before_source])
    actual = history(merged, target_id)
    assert actual == expected, f"{winner}: expected 6 original snapshots with matching IDs, order and values, got {len(actual)}"
    assert history(target, target_id) == expected and history(merged, book_id) == book_history
    record = current(merged, title)
    assert record["id"] == target_id
    winning_payload = source_payload if winner == "source" else target_payload
    for key in winning_payload.keys() - {"titleId", "watchedAt"}:
        assert record[key] == winning_payload[key], (winner, key)
    assert datetime.fromisoformat(record["watchedAt"]) == datetime.fromisoformat(winning_payload["watchedAt"])
    assert datetime.fromisoformat(record["updatedAt"]) == datetime.fromisoformat(edit_time(max(6, source_final)))
    assert current(merged, book)["id"] == book_id

    delta = request("/api/sync/pull?" + urlencode({"since": checkpoint}), account=target)["changes"]["logs"]
    assert book_id in {row["id"] for row in delta}
    if winner == "source":
        assert target_id in {row["id"] for row in delta}
    devices_before = len(request("/api/auth/devices", account=target))
    replay_pair = request("/api/auth/pair", body=pair)
    devices_after = len(request("/api/auth/devices", account=target))
    assert history(replay_pair, target_id) == expected and current(replay_pair, title)["id"] == target_id
    fresh = request("/api/auth/pair", body={"code": target["pairingCode"]})
    restored = request("/api/sync/pull", account=fresh)["changes"]["logs"]
    assert {row["id"] for row in restored} == {target_id, book_id}
    assert history(fresh, target_id) == expected

    old_change = log_change(source_id, 9, {**winning_payload, "note": "pending edit from the retired ID"})
    send_change(source, old_change, expected=401)
    assert history(unrelated, target_id) == [] and history(unrelated, source_id) == []
    blocked = send_change(unrelated, {**old_change, "id": target_id})
    assert [item["reason"] for item in blocked["rejected"]] == ["not_found"]
    for _ in range(2):
        result = send_change(merged, old_change)
        assert result["accepted"] == [source_id] and not result["rejected"]
    assert current(fresh, title)["id"] == target_id and current(fresh, title)["note"] == old_change["payload"]["note"]
    after_edit = history(fresh, target_id)
    assert len(after_edit) == 7 and {row["id"] for row in expected} <= {row["id"] for row in after_edit}
    assert [item["reason"] for item in send_change(merged, {**old_change, "updatedAt": edit_time(8)})["rejected"]] == ["stale"]
    # The retired ID names the already-removed copy; a delete still requires the live record's ID.
    retired_delete = send_change(merged, log_change(source_id, 10, None, "delete"))
    assert [item["reason"] for item in retired_delete["rejected"]] == ["not_found"]
    assert history(fresh, target_id) == after_edit
    print(f"PASS {winner} version, six original snapshots, canonical ID, cancel/retry, fresh device and retired-ID push "
          f"(devices after retry {devices_before} → {devices_after})")


def verify_tombstones():
    target, source = register(), register()
    shared, distinct, target_id, deleted_id, distinct_id = [str(uuid4()) for _ in range(5)]
    canonical = version(shared, "target", 1)
    assert send_change(target, log_change(target_id, 2, canonical), add_title="series")["rejected"] == []
    for title, record, title_type in [(shared, deleted_id, None), (distinct, distinct_id, "series")]:
        assert send_change(source, log_change(record, 3, version(title, "source", 1)),
                           add_title=title_type)["rejected"] == []
        assert send_change(source, log_change(record, 4, None, "delete"))["accepted"] == [record]

    before = history(target, target_id)
    merged = request("/api/auth/pair", body={"code": target["pairingCode"], "oldUserId": source["userId"]})
    rows = request("/api/sync/pull", account=merged)["changes"]["logs"]
    deleted_rows = [row for row in rows if row["deletedAt"] is not None]
    assert {row["id"] for row in deleted_rows} == {deleted_id, distinct_id}
    assert all(datetime.fromisoformat(row["deletedAt"]) == datetime.fromisoformat(edit_time(4)) for row in deleted_rows)
    assert history(merged, deleted_id) == [] and history(merged, distinct_id) == []

    collision = send_change(merged, log_change(deleted_id, 5, version(shared, "source", 2)))
    assert [failure["reason"] for failure in collision["rejected"]] == ["stale"]
    assert history(merged, target_id) == before and current(merged, shared)["note"] == canonical["note"]
    restored = send_change(merged, log_change(distinct_id, 5, version(distinct, "source", 2)))
    assert restored["accepted"] == [distinct_id] and current(merged, distinct)["id"] == distinct_id
    assert len(history(merged, distinct_id)) == 2
    print("PASS moved tombstones retain ID and deletion time; a live sibling blocks revival and a distinct record can recover")


verify_pair("source", 7)
verify_pair("target", 5)
verify_pair("tie", 6)
verify_tombstones()
