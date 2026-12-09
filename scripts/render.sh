#!/usr/bin/env bash
# 単一 .d2 を tala レイアウト + IPA フォントで out/ にビルドする (レイアウト確認用)
# ファイルの位置のままコンパイルする (相対 import はファイル位置から解決する)
# usage: ./scripts/render.sh works/foo.d2 [png|svg]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

FILE="${1:?usage: render.sh <file.d2> [png|svg]}"
FMT="${2:-png}"
OUT="out/${FILE%.*}.${FMT}"

mkdir -p "$(dirname "$OUT")"

d2 --layout=tala --font-regular=./fonts/opentype/ipafont-gothic/ipag.ttf "$FILE" "$OUT"
echo "rendered: $OUT"
