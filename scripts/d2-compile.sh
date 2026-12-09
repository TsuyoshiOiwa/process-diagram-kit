#!/usr/bin/env bash
# 1 つの .d2 を tala + IPA フォントでコンパイルする。
# レイアウトとフォントは scripts/d2-flags.sh（Makefile の fmt / validate と同じ）。
#
# d2 v0.9.0 は import と icon を、渡したファイルの位置から解決する。
# ファイルに書かれた @../lib の段数と、実際のディレクトリ深さが一致すればその場でコンパイルする。
# 一致しないときは、tmp/ 配下のこの実行専用の位置へ置いてからコンパイルする。
# 消し忘れは make clean が tmp/ ごと削除する。
#
# usage: scripts/d2-compile.sh <file.d2> <output> [d2 の追加フラグ...]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
# shellcheck source=d2-flags.sh
source "$ROOT/scripts/d2-flags.sh"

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

# 行コメントと行末コメントを除いた本文から @../lib の段数を集める。
body="$(awk '
  {
    sub(/[[:space:]]+#.*$/, "")
    if ($0 ~ /^[[:space:]]*#/) next
    if ($0 ~ /^[[:space:]]*$/) next
    print
  }
' "$SRC")"
rels="$(printf '%s\n' "$body" | grep -oE '@(\.\./)+lib' | sed 's/^@//' | sort -u || true)"

import_rel=""
if [[ -n "$rels" ]]; then
  nrels="$(printf '%s\n' "$rels" | grep -c .)"
  if [[ "$nrels" -gt 1 ]]; then
    shown="$(printf '%s\n' "$rels" | sed 's/^/@/' | paste -sd' ' -)"
    echo "d2-compile: import の段数が混在しています ($FILE): $shown" >&2
    echo "d2-compile: 図内の @../lib は同じ段数にしてください" >&2
    exit 1
  fi
  import_rel="$rels"
fi

# ファイルのディレクトリから lib/ までの相対パス (例: ../../lib)。
actual_lib_rel() {
  local dir="$1" root="$2" d parent steps=0 rel="" i=0
  d="$(cd "$dir" && pwd)"
  root="$(cd "$root" && pwd)"
  while [[ "$d" != "$root" ]]; do
    parent="$(dirname "$d")"
    if [[ "$parent" == "$d" ]]; then
      return 1
    fi
    d="$parent"
    steps=$((steps + 1))
  done
  while [[ "$i" -lt "$steps" ]]; do
    rel+="../"
    i=$((i + 1))
  done
  printf '%s\n' "${rel}lib"
}

stage=""
owned=""
cleanup() {
  if [[ -n "$owned" && -d "$owned" ]]; then
    rm -rf "$owned"
  elif [[ -n "$stage" ]]; then
    rm -f "$stage"
  fi
  if [[ -d "$ROOT/tmp" ]]; then
    rmdir "$ROOT/tmp" 2>/dev/null || true
  fi
}
trap cleanup EXIT

compile_path="$SRC"
if [[ -n "$import_rel" ]]; then
  if ! actual="$(actual_lib_rel "$(dirname "$SRC")" "$ROOT")"; then
    echo "d2-compile: ファイルがリポジトリ外です ($FILE)" >&2
    exit 1
  fi
  if [[ "$import_rel" != "$actual" ]]; then
    n="$(printf '%s' "$import_rel" | grep -o '\.\./' | wc -l | tr -d '[:space:]')"
    unique="stage-$$-${RANDOM}"
    mkdir -p "$ROOT/tmp"
    if [[ "$n" -le 1 ]]; then
      stage="$ROOT/tmp/${unique}-$(basename "$SRC")"
    else
      owned="$ROOT/tmp/${unique}"
      stage_dir="$owned"
      extra=$((n - 2))
      i=0
      while [[ "$i" -lt "$extra" ]]; do
        stage_dir+="/d${i}"
        i=$((i + 1))
      done
      mkdir -p "$stage_dir"
      stage="$stage_dir/$(basename "$SRC")"
    fi
    # Git Bash の ln -s は既定でコピーになる、または権限不足で失敗する。
    # リンクでなければコピーしてビルドを続ける。watch の編集追跡はリンクのときだけ有効。
    if ln -sfn "$SRC" "$stage" 2>/dev/null && [[ -L "$stage" ]]; then
      echo "stage: $FILE -> ${stage#"$ROOT"/} (stage $n, link)" >&2
    else
      rm -f "$stage"
      cp "$SRC" "$stage"
      echo "stage: $FILE -> ${stage#"$ROOT"/} (stage $n, copy)" >&2
      echo "d2-compile: シンボリックリンクを作れなかったためコピーしました。make watch では元ファイルの編集は追跡されません ($FILE)" >&2
    fi
    compile_path="$stage"
  fi
fi

mkdir -p "$(dirname "$OUT")"
d2 --layout="$D2_LAYOUT" \
  --font-regular="$D2_FONT" \
  "$@" \
  "$compile_path" \
  "$OUT"
