#!/usr/bin/env bash
# 単一 .d2 を tala レイアウト + IPA フォントで out/ にビルドする (レイアウト確認用)
# import の段数がディレクトリと違う図は scripts/d2-compile.sh が tmp/ に合わせて解決する
# usage: ./scripts/render.sh works/foo.d2 [png|svg]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
"$ROOT/scripts/check-d2-version.sh"

FILE="${1:?usage: render.sh <file.d2> [png|svg]}"
FMT="${2:-png}"
OUT="out/${FILE%.*}.${FMT}"

mkdir -p "$(dirname "$OUT")"
"$ROOT/scripts/d2-compile.sh" "$FILE" "$OUT"
echo "rendered: $OUT"
