# make と scripts/d2-compile.sh が共有する d2 の設定。
# 環境変数と make のコマンドラインが、このファイルの値より優先される。
# 値に引用符は付けない（Makefile は引用符を除いて読む）。
#
# D2_BIN: d2 本体。既定は PATH の d2。
#   上書き: 環境変数 D2_BIN、make D2_BIN=...、または make D2=...
#   make D2= は「バイナリ」または「バイナリ + 引数」。本体は先頭の語
#   （$(firstword $(D2)) と同じ）。
# D2_LAYOUT: レイアウトエンジン。既定は tala。make D2_LAYOUT= で上書き。
# D2_FONT: 通常フォント。
D2_BIN=d2
D2_LAYOUT=tala
D2_FONT=./fonts/opentype/ipafont-gothic/ipag.ttf
