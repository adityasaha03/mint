#!/usr/bin/env bash
set -euo pipefail

# Execute Mint's Linux Chromium, report, and SQLCipher probes in isolated logs
# without modifying system certificate trust or bypassing TLS verification.

PROBE_LOG_DIR="${PROBE_LOG_DIR:?Set PROBE_LOG_DIR to an isolated log directory}"
mkdir -p "$PROBE_LOG_DIR"

command -v certutil >/dev/null 2>&1 || { echo "Missing NSS certutil" >&2; exit 1; }
command -v openssl >/dev/null 2>&1 || { echo "Missing openssl" >&2; exit 1; }
command -v pdftotext >/dev/null 2>&1 || { echo "Missing pdftotext" >&2; exit 1; }

if [ ! -f bridge/build/host.cp ]; then
  echo "Missing bridge/build/host.cp. Run ./gradlew :bridge:hostClasspath first." >&2
  exit 1
fi

export LAB_CP
LAB_CP="$(cat bridge/build/host.cp)"

if [ -z "${CHROMIUM:-}" ]; then
  CHROMIUM="$(python3 -c 'from playwright.sync_api import sync_playwright
with sync_playwright() as p:
    print(p.chromium.executable_path)')"
  export CHROMIUM
fi

test -x "$CHROMIUM" || { echo "Chromium executable not found at $CHROMIUM" >&2; exit 1; }

run_probe() {
  local name="$1"
  local script="$2"
  echo "==> Running $name ($script)"
  if python3 "$script" >"$PROBE_LOG_DIR/${name}.log" 2>&1; then
    echo "PASS $name" | tee -a "$PROBE_LOG_DIR/summary.txt"
  else
    echo "FAIL $name" | tee -a "$PROBE_LOG_DIR/summary.txt"
    tail -n 60 "$PROBE_LOG_DIR/${name}.log" >&2 || true
    exit 1
  fi
}

: > "$PROBE_LOG_DIR/summary.txt"
run_probe "desktop_test" "probes/desktop_test.py"
run_probe "reports_test" "probes/reports_test.py"
run_probe "ledger_test" "probes/ledger_test.py"
run_probe "mobile_storage_test" "probes/mobile_storage_test.py"

echo "==> All Linux probes passed"
