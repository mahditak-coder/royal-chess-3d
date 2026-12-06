#!/usr/bin/env bash
# Run all JVM tests (rules + AI). No network, no Android runtime needed.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
mkdir -p tests/build
javac -encoding UTF-8 -d tests/build \
  $(find app/src/main/java/com/royalchess/engine app/src/main/java/com/royalchess/gfx/ShaderSources.java tests/java -name '*.java')
java -cp tests/build com.royalchess.tests.ChessTests
java -cp tests/build com.royalchess.tests.AiTests
java -cp tests/build com.royalchess.tests.ShaderTests
