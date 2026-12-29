#!/usr/bin/env bash
# Launcher for Arch (and any other Linux). Mirror of run-injector.cmd.
#
#   ./run-injector.sh            # UI
#   ./run-injector.sh --list     # same CLI as the jar
#
# Needs a JDK 21+: pacman -S jdk-openjdk
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
jar="$here/build/libs/injector.jar"

if [[ ! -f "$jar" ]]; then
  echo "injector.jar not built. Run: ./gradlew -p injector jar" >&2
  exit 1
fi

java_bin=""
for candidate in "${JAVA_HOME:+$JAVA_HOME/bin/java}" java; do
  [[ -n "$candidate" ]] || continue
  if command -v "$candidate" >/dev/null 2>&1; then
    version="$("$candidate" -version 2>&1 | head -1 | sed -E 's/.*"([0-9]+).*/\1/')"
    if [[ "${version:-0}" -ge 21 ]]; then
      java_bin="$candidate"
      break
    fi
  fi
done

if [[ -z "$java_bin" ]]; then
  echo "no JDK 21+ found; install with: sudo pacman -S jdk-openjdk" >&2
  exit 1
fi

# Attaching needs the same two flags on Linux too; -XX:+EnableDynamicAgentLoading
# only silences the JVM's own warning in newer JDKs.
exec "$java_bin" -jar "$jar" "$@"
