#!/bin/sh
# Bangun mesin untuk x86, unduh model asli, dan jalankan dua generasi nyata.
set -eu
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
cmake -S app/src/main/cpp -B build-host -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
    -DCMAKE_CXX_FLAGS="-I$JAVA_HOME/include -I$JAVA_HOME/include/linux" >/dev/null
cmake --build build-host --target lvbridge -j "$(nproc)" >/dev/null
mkdir -p build-java
javac -encoding UTF-8 -d build-java app/src/main/java/id/localvideo/studio/core/*.java \
    app/src/main/java/id/localvideo/studio/NativeEngine.java ci/e2e/EndToEnd.java
run() { java -Djava.awt.headless=true -Djava.library.path=build-host -cp build-java EndToEnd "$@"; }
run download
run run 1
run run 2
