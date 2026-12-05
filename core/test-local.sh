#!/usr/bin/env bash
# Compiles and tests the pure-Kotlin core with only a Gradle distribution installed (no network).
set -euo pipefail
cd "$(dirname "$0")"
L=${GRADLE_HOME:-/opt/gradle}/lib
OUT=$(mktemp -d)
CP="$L/kotlin-stdlib-2.0.21.jar:$L/annotations-24.0.1.jar"
TOOL="$L/kotlin-compiler-embeddable-2.0.21.jar:$CP:$L/kotlin-script-runtime-2.0.21.jar:$L/kotlin-reflect-2.0.21.jar:$L/trove4j-1.0.20200330.jar:$L/kotlinx-coroutines-core-jvm-1.6.4.jar"
TCP="$CP:$L/junit-4.13.2.jar:$L/hamcrest-core-1.3.jar"
java -cp "$TOOL" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$TCP" -d "$OUT" src/main/kotlin src/test/kotlin
TESTS=$(cd src/test/kotlin && find . -name '*Test.kt' | sed 's|^\./||;s|\.kt$||;s|/|.|g' | sort)
java -cp "$OUT:$TCP" org.junit.runner.JUnitCore $TESTS
