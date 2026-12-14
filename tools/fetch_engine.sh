#!/bin/sh
# Mengambil stable-diffusion.cpp (MIT) pada commit yang sudah dipakai saat kode ini ditulis.
set -eu
COMMIT=786ac39b36526c7d1b880b4f5bb316d278dc7b75
DIR="$(dirname "$0")/../third_party/stable-diffusion.cpp"

mkdir -p "$DIR"
cd "$DIR"
[ -d .git ] || git init -q
git remote get-url origin >/dev/null 2>&1 || git remote add origin https://github.com/leejet/stable-diffusion.cpp
git fetch -q --depth 1 origin "$COMMIT"
git checkout -q "$COMMIT"
git submodule update --init --depth 1 ggml
echo "Mesin siap: $COMMIT"
