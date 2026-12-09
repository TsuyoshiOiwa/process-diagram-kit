#!/usr/bin/env bash
# 動作確認済みの d2 v0.9.0 以外では、対応バージョンと導入方法を表示して失敗する。
# v0.10 対応は別作業。このスクリプトでは通さない。
set -euo pipefail

REQUIRED="v0.9.0"
RELEASE_URL="https://github.com/d2lang/d2/releases/tag/${REQUIRED}"

print_install_help() {
  cat >&2 <<EOF
このリポジトリで動作確認済みの d2 は ${REQUIRED} です。v0.10.x では図のコンパイルに失敗します。
macOS / Linux では次で ${REQUIRED} を導入します。
  curl -fsSL https://d2lang.com/install.sh | sh -s -- --version ${REQUIRED} --method=standalone
導入後、d2 --version が ${REQUIRED} になることを確認してください。
別バージョンが PATH で優先されるときは which d2 で実体を確認してください。
Windows は ${RELEASE_URL} の d2-${REQUIRED}-windows-amd64.msi を使います。
手順の詳細は README の「d2 の導入 (${REQUIRED} を指定)」です。
EOF
}

if ! command -v d2 >/dev/null 2>&1; then
  echo "error: d2 コマンドが見つかりません。" >&2
  print_install_help
  exit 1
fi

version_output="$(d2 --version 2>&1 || true)"
actual="$(printf '%s\n' "$version_output" | head -n 1 | tr -d '\r')"
actual="${actual#"${actual%%[![:space:]]*}"}"
actual="${actual%"${actual##*[![:space:]]}"}"

if [ "$actual" != "$REQUIRED" ]; then
  if [ -z "$actual" ]; then
    echo "error: d2 のバージョンを判定できませんでした。" >&2
  else
    echo "error: d2 のバージョンが対応外です (検出: ${actual})。" >&2
  fi
  print_install_help
  exit 1
fi
