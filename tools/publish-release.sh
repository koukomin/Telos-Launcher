#!/usr/bin/env bash
# Publish only a complete, verified payload produced by this exact GitHub run.
set -euo pipefail
export LC_ALL=C
TAG="${1:?release tag}"
ASSETS="${2:?staged asset directory}"
NOTES="${3:?release notes file}"
: "${GITHUB_SHA:?}" "${GITHUB_REF:?}" "${GITHUB_REPOSITORY:?}" "${RUNNER_TEMP:?}"

if [[ "$TAG" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  CHANNEL=android
  TITLE="Telos $TAG"
  PRE=false
  test "$TAG" = "v$(sed -n 's/^versionName=//p' version.properties)"
  [[ "$GITHUB_REF" = refs/heads/main || "$GITHUB_REF" = "refs/tags/$TAG" ]]
elif [[ "$TAG" =~ ^(desktop|linux-de)-v(2\.0\.[1-9][0-9]*)-([0-9a-f]{40})$ ]]; then
  CHANNEL="${BASH_REMATCH[1]}"
  VERSION="${BASH_REMATCH[2]}"
  test "${BASH_REMATCH[3]}" = "$GITHUB_SHA"
  test "$VERSION" = "2.0.$GITHUB_RUN_NUMBER"
  test "$GITHUB_REF" = refs/heads/main
  if [ "$CHANNEL" = desktop ]; then TITLE="Telos Desktop VM $VERSION"; else TITLE="Telos Native Linux DE $VERSION"; fi
  PRE=true
else
  echo "Invalid release tag: $TAG" >&2
  exit 1
fi

test "$(git rev-parse HEAD)" = "$GITHUB_SHA"
git fetch origin refs/heads/main
git merge-base --is-ancestor "$GITHUB_SHA" FETCH_HEAD

remote_commit() {
  git ls-remote origin "refs/tags/$TAG" "refs/tags/$TAG^{}" | tail -n 1 | cut -f1
}
REMOTE_COMMIT=$(remote_commit)
if [ -n "$REMOTE_COMMIT" ] || [ "$GITHUB_REF" != refs/heads/main ]; then
  test "$REMOTE_COMMIT" = "$GITHUB_SHA"
else
  # Non-forced create only. Never move an existing tag.
  git push origin "$GITHUB_SHA:refs/tags/$TAG"
fi
test "$(remote_commit)" = "$GITHUB_SHA"

WORK=$(mktemp -d "$RUNNER_TEMP/publish-release.XXXXXX")
trap 'rm -rf "$WORK"' EXIT
REPO_API="repos/$GITHUB_REPOSITORY"
if ! gh release view "$TAG" --repo "$GITHUB_REPOSITORY" >/dev/null 2>&1; then
  flags=(--draft --verify-tag --title "$TITLE" --notes-file "$NOTES")
  if [ "$PRE" = true ]; then flags+=(--prerelease); fi
  gh release create "$TAG" --repo "$GITHUB_REPOSITORY" "${flags[@]}"
fi

RELEASE_ID=$(gh release view "$TAG" --repo "$GITHUB_REPOSITORY" --json databaseId --jq .databaseId)
[[ "$RELEASE_ID" =~ ^[0-9]+$ ]]

release_state() {
  gh api "$REPO_API/releases/$RELEASE_ID" > "$WORK/release.json"
  jq -e --arg tag "$TAG" --argjson id "$RELEASE_ID" \
    '.id == $id and .tag_name == $tag' "$WORK/release.json" >/dev/null
}
require_draft() {
  release_state
  jq -e '.draft == true' "$WORK/release.json" >/dev/null
  test "$(remote_commit)" = "$GITHUB_SHA"
}
remote_assets() {
  gh api "$REPO_API/releases/$RELEASE_ID/assets?per_page=100" --paginate --slurp > "$WORK/assets.json"
}

release_state
if jq -e '.draft == false' "$WORK/release.json" >/dev/null; then
  # Reruns check the already-published release; never overwrite its binaries.
  jq -e --argjson pre "$PRE" '.prerelease == $pre' "$WORK/release.json" >/dev/null
  mkdir "$WORK/existing"
  gh release download "$TAG" --repo "$GITHUB_REPOSITORY" --pattern SHA256SUMS.txt --dir "$WORK/existing"
  remote_assets
  python3 tools/release-assets.py verify-remote "$TAG" "$WORK/existing/SHA256SUMS.txt" "$WORK/assets.json"
  exit 0
fi

# Only this precise draft is eligible. Reject unexpected assets rather than
# touching other channels or historical payloads. Retry expected names only.
require_draft
remote_assets
python3 tools/release-assets.py pending "$TAG" "$WORK/assets.json" "$ASSETS" > "$WORK/pending.txt"
mapfile -t pending < "$WORK/pending.txt"
if [ "${#pending[@]}" -gt 0 ]; then
  uploads=()
  for name in "${pending[@]}"; do uploads+=("$ASSETS/$name"); done
  # The CLI resolves a tag; recheck the ID before upload and verify the same
  # numeric draft afterwards. Publishers own disjoint immutable tags.
  test "$(gh release view "$TAG" --repo "$GITHUB_REPOSITORY" --json databaseId --jq .databaseId)" = "$RELEASE_ID"
  require_draft
  gh release upload "$TAG" --repo "$GITHUB_REPOSITORY" "${uploads[@]}" --clobber
fi
verified=false
for attempt in 1 2 3; do
  if remote_assets && python3 tools/release-assets.py verify-remote "$TAG" \
      "$ASSETS/SHA256SUMS.txt" "$WORK/assets.json" --local "$ASSETS"; then
    verified=true
    break
  fi
  sleep 5
done
test "$verified" = true
require_draft

LATEST=false
if [ "$CHANNEL" = android ]; then
  # Only Android releases may be Latest; compare numeric tags so slower older
  # Android builds never displace the current release.
  export TAG
  LATEST_TAG=$(gh release view --repo "$GITHUB_REPOSITORY" --json tagName --jq .tagName)
  export LATEST_TAG
  LATEST=$(python3 - <<'PY'
import os, re
def version(tag):
    return tuple(map(int, tag[1:].split("."))) if re.fullmatch(r"v[0-9]+\.[0-9]+\.[0-9]+", tag) else ()
print(str(version(os.environ["TAG"]) >= version(os.environ["LATEST_TAG"])).lower())
PY
)
fi

# Finalize the exact ID, retaining the already verified tag/commit. Never
# perform a second tag lookup for the final update.
require_draft
gh api --method PATCH "$REPO_API/releases/$RELEASE_ID" \
  -f tag_name="$TAG" -f target_commitish="$GITHUB_SHA" -F draft=false \
  -F prerelease="$PRE" -f make_latest="$LATEST" -f name="$TITLE" \
  -F "body=@$NOTES" > "$WORK/published.json"
jq -e --arg tag "$TAG" --argjson id "$RELEASE_ID" --argjson pre "$PRE" \
  '.id == $id and .tag_name == $tag and .draft == false and .prerelease == $pre' "$WORK/published.json"
test "$(remote_commit)" = "$GITHUB_SHA"
remote_assets
python3 tools/release-assets.py verify-remote "$TAG" \
  "$ASSETS/SHA256SUMS.txt" "$WORK/assets.json" --local "$ASSETS"
