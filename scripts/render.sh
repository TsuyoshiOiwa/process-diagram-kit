#!/usr/bin/env bash
# 単一 .d2 を tala レイアウト + IPA フォントで out/ にビルドする (レイアウト確認用)
# ファイルを repo ルート直下の tmp 配下にコピーしてからビルドすることで @../lib の相対 import を解決する
# usage: ./scripts/render.sh works/foo.d2   (SVG と PNG の両方を out/ に出力)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

FILE="${1:?usage: render.sh <file.d2>}"

TMP="$ROOT/tmp"
mkdir -p "$TMP"

SRC="$TMP/render-$$-$(basename "$FILE")"
trap 'rm -f "$SRC"; rmdir "$TMP" 2>/dev/null || true' EXIT
cp "$FILE" "$SRC"

# Makefile の D2 変数と同じオプション (図内のすべての文字に同じ書体 IPA ゴシックを使う)
for FMT in svg png; do
    OUT="out/${FILE%.*}.${FMT}"
    mkdir -p "$(dirname "$OUT")"
    d2 --layout=tala \
        --font-regular=./fonts/opentype/ipafont-gothic/ipag.ttf \
        --font-bold=./fonts/opentype/ipafont-gothic/ipag.ttf \
        --font-semibold=./fonts/opentype/ipafont-gothic/ipag.ttf \
        --font-italic=./fonts/opentype/ipafont-gothic/ipag.ttf \
        "$SRC" "$OUT"
    echo "rendered: $OUT"
done
