#!/usr/bin/env bash
# Builds everything a Linux machine can run, in one pass.
#
#   ./build.sh              mod jar + injector jar
#   ./build.sh --mod        mod jar only
#   ./build.sh --injector   injector jar only
#
# Needs a JDK 25 (the mod is compiled with --release 25) and network access on
# the first run: Loom downloads Minecraft 26.2 and the Fabric API.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$here"

version="$(sed -n 's/^version=//p' gradle.properties | head -n 1 | tr -d '\r' | tr -d '[:space:]')"
if [[ ! "$version" =~ ^[0-9A-Za-z][0-9A-Za-z._+-]*$ ]]; then
    echo "cannot read a valid version from gradle.properties" >&2
    exit 1
fi

build_mod=1
build_injector=1
for arg in "$@"; do
    case "$arg" in
        --mod) build_mod=1; build_injector=0 ;;
        --injector) build_mod=0; build_injector=1 ;;
        -h|--help) sed -n '2,8p' "$0"; exit 0 ;;
        *) echo "unknown argument: $arg" >&2; exit 2 ;;
    esac
done

java_bin="${JAVA_HOME:+$JAVA_HOME/bin/java}"
java_bin="${java_bin:-java}"
if ! command -v "$java_bin" >/dev/null 2>&1; then
    echo "no java found; install a JDK 25: sudo pacman -S jdk-openjdk (Arch) / sudo apt install openjdk-25-jdk" >&2
    exit 1
fi
major="$("$java_bin" -version 2>&1 | head -1 | sed -E 's/.*"([0-9]+).*/\1/')"
if [[ "${major:-0}" -lt 25 ]]; then
    echo "JDK 25 required, found ${major:-unknown}; the mod targets class file version 69" >&2
    exit 1
fi

chmod +x ./gradlew
if [[ "$build_mod" -eq 1 ]]; then
    echo "[*] building the mod jar"
    ./gradlew build --console=plain
    ls -1 build/libs/*.jar
fi

if [[ "$build_injector" -eq 1 ]]; then
    echo "[*] building injector.jar"
    ./gradlew -p injector jar --console=plain
    ls -1 injector/build/libs/*.jar
fi

echo
echo "[+] done"
if [[ "$build_mod" -eq 1 ]]; then echo "    mod:      $here/build/libs/cheatclient-$version.jar  ->  <instance>/mods/"; fi
if [[ "$build_injector" -eq 1 ]]; then echo "    injector: $here/injector/build/libs/injector.jar  ->  ./injector/run-injector.sh"; fi

exit 0
