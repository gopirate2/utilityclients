#!/usr/bin/env bash
# Build and install from this Linux source folder, or install a supplied bundle.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source_given=0; offline=0; no_runtime=0
remaining=("$@")
while [[ ${#remaining[@]} -gt 0 ]]; do
    arg="${remaining[0]}"
    case "$arg" in
        --from|--url|--mods-dir)
            [[ ${#remaining[@]} -ge 2 && -n "${remaining[1]}" ]] || { echo "Missing value for $arg" >&2; exit 2; }
            [[ "$arg" == --mods-dir ]] || source_given=1
            remaining=("${remaining[@]:2}") ;;
        --offline) offline=1; remaining=("${remaining[@]:1}") ;;
        --no-runtime) no_runtime=1; remaining=("${remaining[@]:1}") ;;
        --download-java|--no-desktop) remaining=("${remaining[@]:1}") ;;
        -h|--help)
            echo 'Usage: bash setup.sh [--mods-dir PATH] [--offline] [--from BUNDLE | --url HTTPS_URL]'
            echo 'Without a source, builds and checks client plus injector before installation.'
            bash "$here/dist/install.sh" --help; exit 0 ;;
        *) echo "Unknown argument: $arg" >&2; exit 2 ;;
    esac
done
if [[ $source_given -eq 1 ]]; then exec bash "$here/dist/install.sh" "$@"; fi
echo '[setup 1/3] Checking build JDK 25'
JAVA=""
PYTHON="$(command -v python3 || command -v python || true)"
[[ -n "$PYTHON" ]] || { echo 'Python 3.8+ required; install python3 through your distribution package manager.' >&2; exit 1; }
valid_jdk() {
    local home="$1" version
    [[ -x "$home/bin/java" && -x "$home/bin/javac" ]] || return 1
    version="$("$home/bin/java" -version 2>&1)" || return 1
    version="$(printf '%s\n' "$version" | sed -n 's/^\(openjdk\|java\) version "\([0-9][0-9]*\).*/\2/p')"
    [[ "$version" =~ ^[0-9]+$ && "$version" -ge 25 ]]
}
if [[ -n "${JAVA_HOME:-}" ]] && valid_jdk "$JAVA_HOME"; then JAVA="$JAVA_HOME"; fi
if [[ -z "$JAVA" ]] && command -v javac >/dev/null 2>&1; then
    candidate="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
    if valid_jdk "$candidate"; then JAVA="$candidate"; fi
fi
if [[ -z "$JAVA" ]]; then
    [[ $offline -eq 0 && $no_runtime -eq 0 ]] || { echo 'Source builds need a full JDK 25. Set JAVA_HOME before using --offline/--no-runtime.' >&2; exit 1; }
    JAVA="$("$PYTHON" "$here/dist/java-runtime.py" "${XDG_DATA_HOME:-$HOME/.local/share}/utilityclient/runtimes")"
    valid_jdk "$JAVA" || { echo 'Private JDK validation failed.' >&2; exit 1; }
fi
export JAVA_HOME="$JAVA"
export PATH="$JAVA/bin:$PATH"
echo '[setup 2/3] Building and checking client plus injector'
args=(bundle --console=plain)
[[ $offline -eq 0 ]] || args+=(--offline)
(cd "$here" && bash ./gradlew "${args[@]}")
shopt -s nullglob
bundles=("$here/build/dist/"UtilityClient-*.zip)
[[ ${#bundles[@]} -eq 1 ]] || { echo 'Build output is ambiguous; use dist/install.sh --from with the intended bundle.' >&2; exit 1; }
echo '[setup 3/3] Installing and creating application-menu launcher'
exec bash "$here/dist/install.sh" --from "${bundles[0]}" "$@"
