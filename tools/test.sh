#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/core
src=app/src/main/java/io/jora/keyboard
javac -encoding UTF-8 -d build/core "$src"/{Writing,Keys,Lexicon,BanglaContext,Suggest,Grammar,Glide}.java tools/tests/EngineTest.java
java -cp build/core io.jora.keyboard.EngineTest
javac -encoding UTF-8 -d build/core "$src"/{TenorPage,TenorClient}.java tools/tests/TenorTest.java
java -cp build/core io.jora.keyboard.TenorTest "$@"
