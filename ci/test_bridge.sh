#!/bin/sh
# Uji jembatan JNI dengan mesin tiruan. Argumen 1 = folder include stable-diffusion.cpp.
set -eu
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INCLUDE="$1"
JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
OUT="$(mktemp -d)"
g++ -std=c++17 -shared -fPIC -Wall -Wextra -fsanitize=address,undefined \
    -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -I"$INCLUDE" \
    "$ROOT/app/src/main/cpp/bridge.cpp" "$ROOT/ci/mock/mock_sd.cpp" -o "$OUT/liblvbridge.so"
javac -encoding UTF-8 -d "$OUT" \
    "$ROOT/app/src/main/java/id/localvideo/studio/NativeEngine.java" "$ROOT/ci/mock/BridgeTest.java"
# JVM harus memuat runtime sanitizer lebih dulu; kebocoran bawaan JVM diabaikan.
LD_PRELOAD="$(g++ -print-file-name=libasan.so)" ASAN_OPTIONS=detect_leaks=0:handle_segv=0 \
    java -Xcheck:jni -Djava.library.path="$OUT" -cp "$OUT" BridgeTest
rm -rf "$OUT"
