#!/usr/bin/env bash
set -euo pipefail

: "${API_RUNTIME_EXPECTED_VERSION:?Set the expected APP_VERSION for this image}"

prefix="ott-api-verify-${GITHUB_RUN_ID:-local}-${RANDOM}"
api_name="${prefix}-app"
db_name="${prefix}-db"
network_name="${prefix}-network"
responses="$(mktemp -d)"
base_url="http://127.0.0.1:18080"
chatgpt_secret="$(python3 -c 'import secrets; print(secrets.token_urlsafe(32))')"
story_ticket_admin_token="$(python3 -c 'import secrets; print(secrets.token_urlsafe(32))')"

cleanup() {
  docker logs "$api_name" 2>&1 || true
  docker rm -f "$api_name" "$db_name" >/dev/null 2>&1 || true
  docker network rm "$network_name" >/dev/null 2>&1 || true
  rm -rf "$responses"
}
trap cleanup EXIT

docker network create "$network_name" >/dev/null
docker run --detach --name "$db_name" --network "$network_name" \
  --env POSTGRES_DB=watchlog --env POSTGRES_USER=watchlog \
  --env POSTGRES_PASSWORD=verification postgres:16-alpine >/dev/null

db_ready=false
for attempt in {1..60}; do
  if docker exec "$db_name" pg_isready -U watchlog -d watchlog >/dev/null 2>&1; then
    db_ready=true
    break
  fi
  sleep 1
done
if [[ "$db_ready" != true ]]; then
  docker logs "$db_name"
  exit 1
fi

start_api() {
  local image="$1" database="$2" version="$3"
  docker run --detach --name "$api_name" --network "$network_name" \
    --publish 127.0.0.1:18080:8080 \
    --env "DB_URL=jdbc:postgresql://${db_name}:5432/${database}" \
    --env DB_USER=watchlog --env DB_PASSWORD=verification \
    --env "ADMIN_ANALYTICS_TOKEN=${story_ticket_admin_token}" \
    --env "CHATGPT_APP_SECRET=${chatgpt_secret}" \
    --env CHATGPT_OAUTH_ISSUER=https://chatgpt-verify.example/oauth \
    --env CHATGPT_RESOURCE_SERVER_URL=https://chatgpt-verify.example/mcp \
    --env CHATGPT_ACCESS_TOKEN_TTL_SECONDS=6 \
    --env CHATGPT_REFRESH_TOKEN_TTL_SECONDS=6 \
    --env CHATGPT_REVIEW_USERNAME=api-test-reviewer \
    --env CHATGPT_REVIEW_PASSWORD=api-test-review-password \
    --env CHATGPT_REVIEW_PAIRING_CODE=RTQA24AB \
    --env PUBLIC_AI_ORIGIN=https://ai-verify.example \
    --env PUBLIC_AI_ACCESS_TOKEN_TTL_SECONDS=6 \
    --env "APP_VERSION=${version}" "$image" >/dev/null
}

wait_for_api() {
  local expected_version="$1"
  for attempt in {1..120}; do
    if curl --fail --silent --max-time 2 "$base_url/actuator/health" \
      --output "$responses/health.json" && \
      python3 -c 'import json, sys; sys.exit(json.load(open(sys.argv[1])).get("status") != "UP")' \
        "$responses/health.json"; then
      curl --fail --silent --show-error --max-time 5 "$base_url/actuator/info" \
        --output "$responses/info.json"
      python3 -c 'import json, sys; actual = json.load(open(sys.argv[1])).get("app", {}).get("version"); assert actual == sys.argv[2], (actual, sys.argv[2])' \
        "$responses/info.json" "$expected_version"
      return
    fi
    if [[ "$(docker inspect --format '{{.State.Running}}' "$api_name")" != true ]]; then
      return 1
    fi
    sleep 1
  done
  return 1
}

migration_history() {
  docker exec "$db_name" psql -U watchlog -d "$1" --tuples-only --no-align \
    --set ON_ERROR_STOP=1 --command \
    "SELECT string_agg(coalesce(version, '') || ':' || coalesce(checksum::text, '') || ':' || success::text, ',' ORDER BY installed_rank) FROM flyway_schema_history;"
}

start_api ott-api:verify watchlog "$API_RUNTIME_EXPECTED_VERSION"
docker cp "$api_name:/app/app.jar" "$responses/app.jar"
python3 scripts/verify-api-packaging.py "$responses/app.jar"
wait_for_api "$API_RUNTIME_EXPECTED_VERSION"
first_history="$(migration_history watchlog)"
[[ -n "$first_history" ]]
echo "PASS API startup, PostgreSQL migrations, JPA validation and APP_VERSION"
python3 scripts/verify-api-contracts.py --snapshot "$responses/fresh-api.json" --seed
docker exec -i "$db_name" psql -U watchlog -d watchlog --set ON_ERROR_STOP=1 \
  < scripts/verify-chatgpt-fixtures.sql
python3 scripts/verify-chatgpt-contracts.py --base-url "$base_url"
unowned_count="$(docker exec "$db_name" psql -U watchlog -d watchlog --tuples-only --no-align \
  --set ON_ERROR_STOP=1 --command "select count(*) from watch_logs where id='9348e2d0-18f1-4cd8-854e-4e41ec0c0001' and user_id is null")"
[[ "$unowned_count" == "1" ]]
echo "PASS unowned fixture remains outside every account"

docker restart "$api_name" >/dev/null
wait_for_api "$API_RUNTIME_EXPECTED_VERSION"
second_history="$(migration_history watchlog)"
[[ "$first_history" == "$second_history" ]]
python3 scripts/verify-api-contracts.py --snapshot "$responses/fresh-api.json"
echo "PASS API restart with existing PostgreSQL database and unchanged Flyway history"

STORY_TICKET_TEST_ADMIN_TOKEN="$story_ticket_admin_token" \
  python3 scripts/verify-story-ticket-contracts.py --base-url "$base_url"
ticket_identity_count="$(docker exec "$db_name" psql -U watchlog -d watchlog --tuples-only --no-align \
  --set ON_ERROR_STOP=1 --command "
    select count(*) from analytics_events
    where (starts_with(event_name, 'story_ticket_')
        or properties->>'landingPath' in ('/t/[ticket]', '/en/t/[ticket]')
        or properties->>'entryPoint' = 'story_ticket')
      and (user_id is not null or client_id is not null);
  ")"
[[ "$ticket_identity_count" == "0" ]]
echo "PASS story ticket analytics storage excludes account and client IDs"

CALENDAR_TEST_ADMIN_TOKEN="$story_ticket_admin_token" \
  python3 scripts/verify-monthly-calendar.py --base-url "$base_url"

python3 scripts/verify-pair-history.py --base-url "$base_url"

if [[ -n "${API_RUNTIME_BASELINE_IMAGE:-}" ]]; then
  : "${API_RUNTIME_BASELINE_VERSION:?Set the baseline APP_VERSION}"
  docker logs "$api_name"
  docker rm -f "$api_name" >/dev/null
  docker exec "$db_name" createdb -U watchlog watchlog_upgrade

  start_api "$API_RUNTIME_BASELINE_IMAGE" watchlog_upgrade "$API_RUNTIME_BASELINE_VERSION"
  wait_for_api "$API_RUNTIME_BASELINE_VERSION"
  baseline_history="$(migration_history watchlog_upgrade)"
  [[ -n "$baseline_history" ]]
  python3 scripts/verify-api-contracts.py --snapshot "$responses/baseline-api.json" --seed

  docker logs "$api_name"
  docker rm -f "$api_name" >/dev/null
  start_api ott-api:verify watchlog_upgrade "$API_RUNTIME_EXPECTED_VERSION"
  wait_for_api "$API_RUNTIME_EXPECTED_VERSION"
  upgraded_history="$(migration_history watchlog_upgrade)"
  [[ "$upgraded_history," == "$baseline_history,"* ]]
  [[ "$upgraded_history" == "$first_history" ]]
  python3 scripts/verify-api-contracts.py --snapshot "$responses/baseline-api.json"
  echo "PASS API upgrade from baseline image with preserved records and Flyway history"

  docker restart "$api_name" >/dev/null
  wait_for_api "$API_RUNTIME_EXPECTED_VERSION"
  [[ "$upgraded_history" == "$(migration_history watchlog_upgrade)" ]]
  python3 scripts/verify-api-contracts.py --snapshot "$responses/baseline-api.json"
  echo "PASS upgraded API restart with preserved records and Flyway history"
fi
