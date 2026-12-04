#!/usr/bin/env bash
# Compiles and runs the core tests without Minecraft or Gradle.
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -d "$out" src/main/java/dev/sbvalue/core/*.java devtest/dev/sbvalue/CoreTest.java
java -cp "$out" dev.sbvalue.CoreTest
