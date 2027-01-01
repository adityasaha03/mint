#!/usr/bin/env bash
set -euo pipefail

# Opt-in Linux runner for MintBenchmarkKt; writes JSON/CSV outside the Git repo.
REPO_ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
OUT_DIR="${OUT_DIR:-${TMPDIR:-/tmp}/mint-g12-results}"
HEAP="${HEAP:-1536m}"

cd "$REPO_ROOT"
./gradlew --no-daemon :bridge:hostClasspath
LAB_CP="$(cat bridge/build/host.cp)"
COMMIT="$(git rev-parse --short HEAD)"
mkdir -p "$OUT_DIR"

exec java "-Xmx${HEAP}" -cp "$LAB_CP" dev.mint.bridge.benchmarks.MintBenchmarkKt \
  --commit "$COMMIT" \
  --json "$OUT_DIR/mint-bench.json" \
  --csv "$OUT_DIR/mint-bench.csv" \
  "$@"
