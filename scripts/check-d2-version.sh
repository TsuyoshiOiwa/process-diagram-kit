#!/usr/bin/env bash
# 動作確認済みの d2 v0.9.0 以外では、対応バージョンと導入方法を表示して失敗する。
# 許可するのは v0.9.0 のみ。v0.10 対応は別作業。このスクリプトでは通さない。
#
# 使い方:
#   scripts/check-d2-version.sh [d2 のバイナリ]
# 引数があるときはそのバイナリの --version を見る。
# 引数が無いときは PATH の d2 を見る。
# Makefile は $(firstword $(D2)) を渡す。scripts/render.sh は引数なし (PATH の d2)。
#
# PDK_SKIP_D2_VERSION_CHECK=1 のときは警告を出して続行する。
# ソースからビルドした d2 は v0.9.0 のタグでも --version が v0.8.1-HEAD になる。
set -euo pipefail

REQUIRED="v0.9.0"
RELEASE_URL="https://github.com/d2lang/d2/releases/tag/${REQUIRED}"
D2_BIN="${1:-d2}"

print_install_help() {
  cat >&2 <<EOF
このリポジトリで動作確認済みの d2 は ${REQUIRED} です。v0.10.x では図のコンパイルに失敗します。
macOS / Linux では次で ${REQUIRED} を導入します。
  curl -fsSL https://d2lang.com/install.sh | sh -s -- --version ${REQUIRED} --method=standalone
導入後、d2 --version が ${REQUIRED} になることを確認してください。
別バージョンが PATH で優先されるときは which d2 で実体を確認してください。
Windows は ${RELEASE_URL} の d2-${REQUIRED}-windows-amd64.msi を使います。
手順の詳細は README の「d2 の導入 (${REQUIRED} を指定)」です。
確認をやめて続行するには PDK_SKIP_D2_VERSION_CHECK=1 を付けて実行します。
EOF
}

if [ "${PDK_SKIP_D2_VERSION_CHECK:-}" = "1" ]; then
  echo "warning: PDK_SKIP_D2_VERSION_CHECK=1 のため、d2 のバージョン確認をスキップして続行します。動作確認済みは ${REQUIRED} です。v0.10.x では図のコンパイルに失敗することがあります。" >&2
  exit 0
fi

if [[ "$D2_BIN" == */* ]]; then
  if [ ! -x "$D2_BIN" ]; then
    echo "error: d2 コマンドが見つかりません (${D2_BIN})。" >&2
    print_install_help
    exit 1
  fi
elif ! command -v "$D2_BIN" >/dev/null 2>&1; then
  echo "error: d2 コマンドが見つかりません (${D2_BIN})。" >&2
  print_install_help
  exit 1
fi

version_output="$("$D2_BIN" --version 2>&1 || true)"
actual="$(printf '%s\n' "$version_output" | head -n 1 | tr -d '\r')"
actual="${actual#"${actual%%[![:space:]]*}"}"
actual="${actual%"${actual##*[![:space:]]}"}"

# 許可リスト。公式リリースの v0.9.0 のみ。足すときはこの case に追加する。
case "$actual" in
  v0.9.0) ;;
  "")
    echo "error: d2 のバージョンを判定できませんでした (${D2_BIN})。" >&2
    print_install_help
    exit 1
    ;;
  *)
    echo "error: d2 のバージョンが対応外です (検出: ${actual}、バイナリ: ${D2_BIN})。" >&2
    print_install_help
    exit 1
    ;;
esac
