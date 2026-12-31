#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${GRADLE_HOME:?Set GRADLE_HOME to the unpacked Gradle 8.13 directory}"
: "${NANO_JAR:?Point NANO_JAR to nanohttpd-2.3.1.jar}"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
lib="$GRADLE_HOME/lib"
cp="$lib/kotlin-stdlib-2.0.21.jar:$lib/junit-4.13.2.jar:$lib/hamcrest-core-1.3.jar:$NANO_JAR"
java -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect \
  -cp "$cp" -d "$tmp/lab.jar" app/src/main/java/dev/mint/probe/{Rules,TlsProbe,Archive}.kt \
  app/src/test/java/dev/mint/probe/RulesTest.kt probes/Host.kt
export LAB_CP="$cp:$tmp/lab.jar"
java -cp "$LAB_CP" org.junit.runner.JUnitCore dev.mint.probe.RulesTest
python probes/ledger_test.py
python probes/browser_test.py
