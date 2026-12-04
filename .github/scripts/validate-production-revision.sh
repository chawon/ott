#!/usr/bin/env bash
set -euo pipefail

ci_workflow="$1"
sha="${DEPLOY_SHA:-}"

if [[ "${GITHUB_REF:-}" != refs/heads/main ]]; then
    echo 'Run the production deployment workflow from main.' >&2
    exit 1
fi

if [[ ! "$sha" =~ ^[0-9a-f]{40}$ ]]; then
    echo 'Provide a full lowercase commit SHA.' >&2
    exit 1
fi

if ! git merge-base --is-ancestor "$sha" HEAD; then
    echo 'The requested commit is not in the checked-out main history.' >&2
    exit 1
fi

successful_revisions="$(gh api --method GET --paginate \
    "repos/${GITHUB_REPOSITORY}/actions/workflows/${ci_workflow}/runs" \
    -f "head_sha=${sha}" -f branch=main -f status=success -F per_page=100 \
    --jq '.workflow_runs[]
        | select(.status == "completed" and .conclusion == "success")
        | select(.head_repository.id != null and .head_repository.id == .repository.id and .head_branch == "main")
        | select(.event == "push" or .event == "workflow_dispatch")
        | .head_sha')"

if ! grep -Fxq -- "$sha" <<< "$successful_revisions"; then
    echo "No successful ${ci_workflow} run on main was found for the requested commit." >&2
    exit 1
fi

printf 'sha=%s\n' "$sha" >> "$GITHUB_OUTPUT"
