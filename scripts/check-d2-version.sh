#!/usr/bin/env bash
# 動作確認済みの d2 v0.9.0 以外では、対応バージョンと導入方法を表示して失敗する。
# 許可するのは v0.9.0 のみ。v0.10 対応は別作業。このスクリプトでは通さない。
#
# 使い方:
#   scripts/check-d2-version.sh [d2 のバイナリ]
# 引数があるときはそのバイナリの --version を見る。
# 引数が無いときは環境変数 D2_BIN、それも無ければ PATH の d2。
# make と scripts/d2-compile.sh は、scripts/d2-flags.sh で決めた D2_BIN を渡す。
# make D2= のときは、その先頭の語が D2_BIN になっている。
#
# PDK_SKIP_D2_VERSION_CHECK=1 のときだけ、バイナリがある場合に限って
# 警告を出してバージョン判定をスキップする。1 以外 (true や yes) ではスキップしない。
# d2 が無いときはこの変数を付けても導入案内を出して失敗する。
# ソースからビルドした d2 は v0.9.0 のタグでも --version が v0.8.1-HEAD になる。
set -euo pipefail

REQUIRED="v0.9.0"
RELEASE_URL="https://github.com/d2lang/d2/releases/tag/${REQUIRED}"
D2_BIN="${1:-${D2_BIN:-d2}}"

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

if [[ "$D2_BIN" == */* ]]; then
  resolved="$D2_BIN"
else
  resolved="$(command -v "$D2_BIN" 2>/dev/null || true)"
fi

# ディレクトリは -x を通る。実行ファイルだけを d2 とみなす。
if [ -z "$resolved" ] || [ ! -f "$resolved" ] || [ ! -x "$resolved" ]; then
  echo "error: d2 コマンドが見つかりません (${D2_BIN})。" >&2
  print_install_help
  exit 1
fi

if [ "${PDK_SKIP_D2_VERSION_CHECK+x}" = "x" ] && [ "$PDK_SKIP_D2_VERSION_CHECK" != "1" ]; then
  specified="${PDK_SKIP_D2_VERSION_CHECK}"
  if [ -z "$specified" ]; then
    specified="空"
  fi
  echo "warning: PDK_SKIP_D2_VERSION_CHECK は 1 のときだけバージョン確認をスキップします (指定: ${specified})。" >&2
fi

if [ "${PDK_SKIP_D2_VERSION_CHECK:-}" = "1" ]; then
  echo "warning: PDK_SKIP_D2_VERSION_CHECK=1 のため、d2 のバージョン確認をスキップして続行します。動作確認済みは ${REQUIRED} です。v0.10.x では図のコンパイルに失敗することがあります。" >&2
  exit 0
fi

if version_output="$("$resolved" --version 2>&1)"; then
  version_rc=0
else
  version_rc=$?
fi
actual="$(printf '%s\n' "$version_output" | head -n 1 | tr -d '\r')"
actual="${actual#"${actual%%[![:space:]]*}"}"
actual="${actual%"${actual##*[![:space:]]}"}"

if [ "$version_rc" -ne 0 ] || [ -z "$actual" ]; then
  echo "error: d2 のバージョンを判定できませんでした (${resolved})。" >&2
  print_install_help
  exit 1
fi

# 許可リスト。公式リリースの v0.9.0 のみ。足すときはこの case に追加する。
case "$actual" in
  v0.9.0) ;;
  *)
    echo "error: d2 のバージョンが対応外です (検出: ${actual}、バイナリ: ${resolved})。" >&2
    print_install_help
    exit 1
    ;;
esac
