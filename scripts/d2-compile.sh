#!/usr/bin/env bash
# 1 つの .d2 をコンパイルする。
#
# d2 本体は D2_BIN、レイアウトは D2_LAYOUT（scripts/d2-flags.sh と Makefile と共有）。
# make D2= が渡されたときは、その先頭の語で D2_BIN を上書きする。
#
# d2 v0.9.0 は import と icon を、渡したファイルの位置から解決する。
# import 行（...@ または キー: @）の @../lib の段数が、ファイルから lib/ への
# 相対パスと一致すればその場でコンパイルする。
# 一致しないときは tmp/ 配下の mktemp ディレクトリに、段数分の位置と lib への
# リンクを作ってからコンパイルする。終了時にそのディレクトリだけを消す。
#
# usage: scripts/d2-compile.sh <file.d2> <output> [d2 の追加フラグ...]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

FILE="${1:?usage: d2-compile.sh <file.d2> <output> [d2 flags...]}"
OUT="${2:?usage: d2-compile.sh <file.d2> <output> [d2 flags...]}"
shift 2

# フラグファイルは未設定の変数だけ埋める。環境変数と make の export が優先。
file_bin=""
file_layout=""
file_font=""
while IFS= read -r line || [[ -n "$line" ]]; do
  case "$line" in
    \#*|"") continue ;;
  esac
  key="${line%%=*}"
  val="${line#*=}"
  val="${val#"${val%%[![:space:]]*}"}"
  val="${val%"${val##*[![:space:]]}"}"
  val="${val#\"}"
  val="${val%\"}"
  val="${val#\'}"
  val="${val%\'}"
  case "$key" in
    D2_BIN) file_bin="$val" ;;
    D2_LAYOUT) file_layout="$val" ;;
    D2_FONT) file_font="$val" ;;
  esac
done < "$ROOT/scripts/d2-flags.sh"
D2_BIN="${D2_BIN:-$file_bin}"
D2_LAYOUT="${D2_LAYOUT:-$file_layout}"
D2_FONT="${D2_FONT:-$file_font}"
# make D2= は「バイナリ」または「バイナリ + 引数」。本体は先頭の語。
if [[ -n "${D2:-}" ]]; then
  read -r D2_BIN _ <<< "$D2"
fi

# バージョン確認の差し込み口（#23 の scripts/check-d2-version.sh）。
# この PR では確認本体を呼ばない。
# 二重実行を防ぐ環境変数: PDK_D2_VERSION_CHECKED=1
# 例:
#   if [[ -z "${PDK_D2_VERSION_CHECKED:-}" ]]; then
#     export PDK_D2_VERSION_CHECKED=1
#     "$ROOT/scripts/check-d2-version.sh" "$D2_BIN"
#   fi

if [[ "$FILE" = /* ]]; then
  SRC="$FILE"
else
  SRC="$ROOT/$FILE"
fi
if [[ ! -f "$SRC" ]]; then
  echo "d2-compile: not a file: $FILE" >&2
  exit 1
fi

# import 行だけを残す。...@ と「キー: @」が対象。
# ラベルや Markdown の文字列中の @../lib は数えない。
# 行コメントと行末コメントも除く。
body="$(awk '
  BEGIN { inblock = 0 }
  {
    if (inblock) {
      if ($0 ~ /^[[:space:]]*\|[[:space:]]*$/) inblock = 0
      next
    }
    line = $0
    sub(/[[:space:]]+#.*$/, "", line)
    if (line ~ /^[[:space:]]*#/) next
    if (line ~ /^[[:space:]]*$/) next
    if (line ~ /\|md[[:space:]]*$/ || line ~ /:[[:space:]]*\|[[:space:]]*$/) {
      inblock = 1
      next
    }
    if (line ~ /^[[:space:]]*\.\.\.@(\.\.\/)+lib/) { print line; next }
    if (line ~ /^[[:space:]]*[^[:space:]#][^:]*:[[:space:]]*@(\.\.\/)+lib/) { print line; next }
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

# $1 から $2 への相対パス。どちらのディレクトリも実在すること。
rel_between() {
  local from to i j rel=""
  local -a fp tp
  from="$(cd "$1" && pwd)"
  to="$(cd "$2" && pwd)"
  IFS=/ read -r -a fp <<< "${from#/}"
  IFS=/ read -r -a tp <<< "${to#/}"
  i=0
  while [[ "$i" -lt ${#fp[@]} && "$i" -lt ${#tp[@]} && "${fp[$i]}" == "${tp[$i]}" ]]; do
    i=$((i + 1))
  done
  j="$i"
  while [[ "$j" -lt ${#fp[@]} ]]; do
    rel+="../"
    j=$((j + 1))
  done
  j="$i"
  while [[ "$j" -lt ${#tp[@]} ]]; do
    rel+="${tp[$j]}"
    j=$((j + 1))
    if [[ "$j" -lt ${#tp[@]} ]]; then
      rel+="/"
    fi
  done
  printf '%s\n' "$rel"
}

owned=""
cleanup() {
  if [[ -n "$owned" && -d "$owned" ]]; then
    rm -rf "$owned"
  fi
  if [[ -d "$ROOT/tmp" ]]; then
    rmdir "$ROOT/tmp" 2>/dev/null || true
  fi
}
trap cleanup EXIT

place_link_or_copy() {
  local src="$1" dest="$2"
  if ln -sfn "$src" "$dest" 2>/dev/null && [[ -L "$dest" ]]; then
    return 0
  fi
  rm -rf "$dest"
  if [[ -d "$src" ]]; then
    cp -a "$src" "$dest"
  else
    cp "$src" "$dest"
  fi
  return 1
}

compile_path="$SRC"
if [[ -n "$import_rel" ]]; then
  actual="$(rel_between "$(dirname "$SRC")" "$ROOT/lib")"
  if [[ "$import_rel" != "$actual" ]]; then
    n="$(printf '%s' "$import_rel" | grep -o '\.\./' | wc -l | tr -d '[:space:]')"
    mkdir -p "$ROOT/tmp"
    owned="$(mktemp -d "$ROOT/tmp/stage-XXXXXX")"
    # 段数 n の ../ が、このディレクトリの lib に届くように置く。
    if ! place_link_or_copy "$ROOT/lib" "$owned/lib"; then
      echo "d2-compile: lib をシンボリックリンクにできなかったためコピーしました ($FILE)" >&2
    fi
    # owned/lib に lib がある。ファイルは owned から n 段下げると @../ × n がそこに届く。
    stage_dir="$owned"
    i=1
    while [[ "$i" -le "$n" ]]; do
      stage_dir+="/d${i}"
      i=$((i + 1))
    done
    mkdir -p "$stage_dir"
    stage="$stage_dir/$(basename "$SRC")"
    if place_link_or_copy "$SRC" "$stage"; then
      how="link"
    else
      how="copy"
      echo "d2-compile: シンボリックリンクを作れなかったためコピーしました。make watch では元ファイルの編集は追跡されません ($FILE)" >&2
    fi
    compile_path="$stage"
    echo "stage: $FILE -> ${stage#"$ROOT"/} (stage $n, $how)" >&2
  fi
fi

mkdir -p "$(dirname "$OUT")"
"$D2_BIN" --layout="$D2_LAYOUT" --font-regular="$D2_FONT" \
  "$@" \
  "$compile_path" \
  "$OUT"
