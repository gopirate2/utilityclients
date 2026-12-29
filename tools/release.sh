#!/usr/bin/env bash
# Build, commit, push, and publish a GitHub release of the built jar.
#
#   ./tools/release.sh "message"
#   ./tools/release.sh --no-push "message"    build + commit, leave the push to you
#
# Needs:
#   * a git remote named origin pointing at the GitHub repository
#   * GH_TOKEN (or GITHUB_TOKEN) with repo scope, read from the environment
#
# The release version is read from gradle.properties; every run tags the
# published commit as v<version>-<sha>, so releases never collide.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$root"

push=1
message=""
for arg in "$@"; do
    case "$arg" in
        --no-push) push=0 ;;
        -h|--help) sed -n '2,12p' "$0"; exit 0 ;;
        -*) echo "unknown option: $arg" >&2; exit 2 ;;
        *) message="$arg" ;;
    esac
done
[[ -n "$message" ]] || message="build: update client"

PYTHON="$(command -v python || command -v python3 || true)"
[[ -n "$PYTHON" ]] || { echo "python is required to parse GitHub API responses" >&2; exit 1; }

version="$(sed -n 's/^version=//p' gradle.properties | head -n 1 | tr -d '\r' | tr -d '[:space:]')"
if [[ ! "$version" =~ ^[0-9A-Za-z][0-9A-Za-z._+-]*$ ]]; then
    echo "cannot read a valid version from gradle.properties" >&2
    exit 1
fi

if ! git rev-parse --git-dir >/dev/null 2>&1; then
    echo "not a git repository: $root" >&2
    exit 1
fi
if ! git remote get-url origin >/dev/null 2>&1; then
    echo "no 'origin' remote; add it with:" >&2
    echo "  git remote add origin https://github.com/<user>/<repo>.git" >&2
    exit 1
fi

repo="$(git remote get-url origin \
    | sed -E 's#(git@|https://)github\.com[:/]##; s#\.git$##')"
token="${GH_TOKEN:-${GITHUB_TOKEN:-}}"

echo "[*] building"
./gradlew build --console=plain >/dev/null
./gradlew -p injector jar --console=plain >/dev/null

jar="build/libs/cheatclient-$version.jar"
injector="injector/build/libs/injector.jar"
[[ -f "$jar" ]] || { echo "missing $jar" >&2; exit 1; }

echo "[*] committing"
# Keep build logs and other local-only files out of the release commit.
allowlist=(
    src injector linux dist tools docs native gradle vendor
    build.gradle settings.gradle gradle.properties gradlew gradlew.bat \
    .gitattributes .gitignore README.md LICENSE \
)
git add -A -- "${allowlist[@]}" ':(exclude)linux/logs' ':(exclude)*.log'
# The vendored Baritone jar is embedded by build.gradle, so a tracked edit to it
# must be committed with the release. Refuse to tag if any tracked change would
# stay behind outside the allowlist.
outside="$(git status --porcelain --untracked-files=no -- . \
    "${allowlist[@]/#/:(exclude)}" ':(exclude)linux/logs' ':(exclude)*.log')"
if [[ -n "$outside" ]]; then
    echo "tracked changes remain outside the release allowlist:" >&2
    printf '%s\n' "$outside" >&2
    exit 1
fi
if git diff --cached --quiet; then
    echo "    nothing to commit"
else
    git commit -q -m "$message"
fi

commit="$(git rev-parse HEAD)"
sha="${commit:0:7}"
tag="v$version-$sha"

echo "[*] tagging $tag"
git tag -f "$tag" >/dev/null

if [[ "$push" -eq 1 ]]; then
    branch="$(git rev-parse --abbrev-ref HEAD)"
    echo "[*] pushing $branch and $tag"
    git push origin "$branch"
    git push -f origin "$tag"
fi

if [[ "$push" -ne 1 ]]; then
    echo "[*] --no-push: remote release publication skipped"
    exit 0
fi

if [[ -z "$token" ]]; then
    echo
    echo "[!] GH_TOKEN not set: commit and tag are local only, no release created."
    echo "    export GH_TOKEN=<token with repo scope> and rerun, or push and let"
    echo "    .github/workflows/release.yml publish it."
    exit 0
fi

remote_commit="$(curl -fsS \
    -H "Authorization: Bearer $token" \
    -H "Accept: application/vnd.github+json" \
    "https://api.github.com/repos/$repo/git/ref/tags/$tag" \
    | sed -n 's/.*"sha":[[:space:]]*"\([0-9a-f]\{40\}\)".*/\1/p' | head -1)"
[[ "$remote_commit" == "$commit" ]] || { echo "remote tag does not match the built commit" >&2; exit 1; }

echo "[*] creating release $tag"
release_json="$(curl -fsS -X POST \
    -H "Authorization: Bearer $token" \
    -H "Accept: application/vnd.github+json" \
    "https://api.github.com/repos/$repo/releases" \
    -d "$(printf '{"tag_name":"%s","target_commitish":"%s","name":"cheatclient %s (%s)","generate_release_notes":true}' "$tag" "$commit" "$version" "$sha")")"
release_id="$(printf '%s' "$release_json" | "$PYTHON" -c 'import json, sys; print(json.load(sys.stdin)["id"])')"

if [[ -z "$release_id" ]]; then
    echo "release creation failed (does the tag exist on GitHub yet?)" >&2
    exit 1
fi

for asset in "$jar" "$injector"; do
    [[ -f "$asset" ]] || continue
    echo "[*] uploading $(basename "$asset")"
    curl -fsS -X POST \
        -H "Authorization: Bearer $token" \
        -H "Accept: application/vnd.github+json" \
        -H "Content-Type: application/java-archive" \
        --data-binary "@$asset" \
        "https://uploads.github.com/repos/$repo/releases/$release_id/assets?name=$(basename "$asset")" \
        >/dev/null
done

echo "[+] released $tag -> https://github.com/$repo/releases/tag/$tag"
