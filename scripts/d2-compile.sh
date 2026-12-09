#!/usr/bin/env bash
# 1 つの .d2 を tala + IPA フォントでコンパイルする。
#
# d2 v0.9.0 は import と icon を、渡したファイルの位置から解決する。
# ファイルに書かれた @../lib の段数と、実際のディレクトリ深さが一致すればその場でコンパイルする
# (examples/project/ の @../../lib、templates/ や works/ 直下の @../lib)。
# 一致しないとき (例: テンプレートの @../lib を works/sub/ に置いた図) は、
# tmp/ 以下でその段数になる位置へシンボリックリンクを張ってからコンパイルする。
# リンク先は実ファイルなので、watch 中の編集も追跡できる。
#
# usage: scripts/d2-compile.sh <file.d2> <output> [d2 の追加フラグ...]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

FILE="${1:?usage: d2-compile.sh <file.d2> <output> [d2 flags...]}"
OUT="${2:?usage: d2-compile.sh <file.d2> <output> [d2 flags...]}"
shift 2

if [[ "$FILE" = /* ]]; then
  SRC="$FILE"
else
  SRC="$ROOT/$FILE"
fi
if [[ ! -f "$SRC" ]]; then
  echo "d2-compile: not a file: $FILE" >&2
  exit 1
fi

decision="$(python3 - "$ROOT" "$SRC" << 'PY'
import os, re, sys
root, src = sys.argv[1], sys.argv[2]
text = open(src, encoding="utf-8").read()
match = re.search(r"@((?:\.\./)+)lib\b", text)
if not match:
    print("inplace")
    raise SystemExit(0)
prefix = match.group(1) + "lib"
actual = os.path.relpath(os.path.join(root, "lib"), os.path.dirname(os.path.abspath(src)))
if prefix == actual:
    print("inplace")
else:
    print("stage", prefix.count(".."))
PY
)"

stage=""
stage_dir=""
cleanup() {
  if [[ -n "$stage" ]]; then
    rm -f "$stage"
  fi
  if [[ -n "$stage_dir" ]]; then
    dir="$stage_dir"
    while [[ "$dir" == "$ROOT/tmp"* && "$dir" != "$ROOT" ]]; do
      rmdir "$dir" 2>/dev/null || break
      dir="$(dirname "$dir")"
    done
  fi
}
trap cleanup EXIT

compile_path="$SRC"
if [[ "$decision" == stage\ * ]]; then
  n="${decision#stage }"
  stage_dir="$ROOT/tmp"
  i=1
  while [[ "$i" -lt "$n" ]]; do
    stage_dir+="/d${i}"
    i=$((i + 1))
  done
  mkdir -p "$stage_dir"
  stage="$stage_dir/stage-$$-$(basename "$SRC")"
  ln -sfn "$SRC" "$stage"
  compile_path="$stage"
  echo "stage: $FILE -> ${stage#"$ROOT"/} ($decision)" >&2
fi

mkdir -p "$(dirname "$OUT")"
d2 --layout=tala \
  --font-regular="$ROOT/fonts/opentype/ipafont-gothic/ipag.ttf" \
  "$@" \
  "$compile_path" \
  "$OUT"
