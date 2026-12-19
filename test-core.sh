#!/bin/sh
# Compiles and tests :core using only the jars bundled with a Gradle installation (offline).
set -eu
G="${GRADLE_HOME:-/opt/gradle}/lib"
OUT="$(mktemp -d)"
CP="$G/kotlin-stdlib-2.0.21.jar:$G/junit-4.13.2.jar:$G/hamcrest-core-1.3.jar"
java -cp "$G/kotlin-compiler-embeddable-2.0.21.jar:$G/kotlin-stdlib-2.0.21.jar:$G/kotlin-script-runtime-2.0.21.jar:$G/kotlin-reflect-2.0.21.jar:$G/trove4j-1.0.20200330.jar:$G/kotlin-daemon-embeddable-2.0.21.jar:$G/annotations-24.0.1.jar:$G/kotlinx-coroutines-core-jvm-1.6.4.jar" \
  org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$CP" -d "$OUT" core/src
java -cp "$OUT:$CP" org.junit.runner.JUnitCore \
  id.pondok.core.ZipTest id.pondok.core.PathAndTarTest id.pondok.core.DownloadTest \
  id.pondok.core.WorkerTest id.pondok.core.BackupTest id.pondok.core.TextTest id.pondok.core.ScriptTest id.pondok.core.PairingLogTest id.pondok.core.LinkEmulationTest id.pondok.core.TreeImportTest id.pondok.core.ProcessTreeTest id.pondok.core.ZipSkipTest
rm -rf "$OUT"
