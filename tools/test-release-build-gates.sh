#!/usr/bin/env bash
# Dry-run real Gradle graphs with missing signing configuration; never builds/publishes APKs.
set -euo pipefail
ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
fixture="$(mktemp -d "${TMPDIR:-/tmp}/kinetic-build-gates.XXXXXX")"
trap 'rm -rf -- "$fixture"' EXIT
cd "$ROOT_DIR"
gradle_home="${GRADLE_USER_HOME:-$HOME/.gradle}"
common=(--dry-run --no-daemon --console=plain -g "$gradle_home" "-Duser.home=$fixture" "-PkineticSigningProperties=$fixture/signing.properties")

./gradlew :androidApp:compileReleaseKotlin :androidApp:lintRelease "${common[@]}"
for task in assembleRelease bundleRelease; do
    if ./gradlew ":androidApp:$task" -PkineticUnsignedReleaseChecks=true "${common[@]}" > "$fixture/unsigned.log" 2>&1; then
        printf 'Unsigned checks unexpectedly allowed %s\n' "$task" >&2
        exit 1
    fi
    grep -Fq 'unsigned release checks cannot package a production release' "$fixture/unsigned.log"
done
if ./gradlew :androidApp:assembleRelease "${common[@]}" > "$fixture/missing.log" 2>&1; then
    printf 'Production packaging unexpectedly allowed missing signing configuration\n' >&2
    exit 1
fi
grep -Fq 'Cannot build a production release because signing is not configured' "$fixture/missing.log"
printf 'Release build gates: 4 dry-run assertions passed.\n'
