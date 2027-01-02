#!/usr/bin/env bash
set -euo pipefail

# Build offline and PC-enabled debug APKs sequentially on the same clean runner,
# preserve each artifact immediately before switching build flags, and verify
# the pair with probes/verify_apks.py.

OUT_DIR="${OUT_DIR:?Set OUT_DIR to an isolated temporary directory}"
LOG_DIR="${LOG_DIR:?Set LOG_DIR to an isolated log directory}"
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?ANDROID_HOME must be set}}"
BUILD_TOOLS="$SDK_ROOT/build-tools/35.0.0"

mkdir -p "$OUT_DIR" "$LOG_DIR/offline" "$LOG_DIR/pc"

echo "==> Running Android unit tests"
./gradlew --no-daemon :app:testDebugUnitTest :mobile:testDebugUnitTest

echo "==> Building offline debug APK and running lint"
./gradlew --no-daemon :mobile:assembleDebug :mobile:lintDebug
cp mobile/build/outputs/apk/debug/mobile-debug.apk "$OUT_DIR/mint-offline-debug.apk"
if [ -d mobile/build/reports ]; then
  cp -r mobile/build/reports/. "$LOG_DIR/offline/"
fi

echo "==> Building PC-enabled debug APK and running lint"
./gradlew --no-daemon -PpcManager=true :mobile:assembleDebug :mobile:lintDebug
cp mobile/build/outputs/apk/debug/mobile-debug.apk "$OUT_DIR/mint-pc-debug.apk"
if [ -d mobile/build/reports ]; then
  cp -r mobile/build/reports/. "$LOG_DIR/pc/"
fi

echo "==> Verifying paired debug APKs with probes/verify_apks.py"
python3 probes/verify_apks.py \
  "$OUT_DIR/mint-offline-debug.apk" \
  "$OUT_DIR/mint-pc-debug.apk" \
  --tools "$BUILD_TOOLS" \
  --desktop desktop/dist | tee "$LOG_DIR/verify_apks.log"

(
  cd "$OUT_DIR"
  sha256sum mint-offline-debug.apk mint-pc-debug.apk > SHA256SUMS.txt
)

cat > "$OUT_DIR/BUILD_METADATA.txt" <<EOF
commit=${GITHUB_SHA:-$(git rev-parse HEAD)}
variants=mint-offline-debug.apk,mint-pc-debug.apk
signer=disposable-ci-debug-keystore (not upgrade-compatible with other machines or owner release keys)
EOF

echo "==> Verified debug APK pair successfully"
cat "$OUT_DIR/SHA256SUMS.txt"
