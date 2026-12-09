# 既定値は scripts/d2-flags.sh。環境変数とコマンドラインが優先される。
# D2 は「バイナリ」または「バイナリ + 引数」。先頭の語が本体（$(firstword $(D2))）。
# make D2= はその語で D2_BIN を上書きする。d2-compile.sh も同じ D2_BIN / D2_LAYOUT を使う。
define read_flag
$(shell awk -F= '$$1=="$(1)" { sub(/^[^=]*=/,""); gsub(/["'\'']/,""); print }' scripts/d2-flags.sh)
endef
D2_BIN    ?= $(call read_flag,D2_BIN)
D2_LAYOUT ?= $(call read_flag,D2_LAYOUT)
D2_FONT   ?= $(call read_flag,D2_FONT)
ifneq ($(filter command line environment,$(origin D2)),)
override D2_BIN := $(firstword $(D2))
endif
D2_CMD = $(D2_BIN) --layout=$(D2_LAYOUT) --font-regular=$(D2_FONT)
ifeq ($(origin D2), undefined)
D2 := $(D2_CMD)
endif
export D2_BIN D2_LAYOUT D2_FONT
SRCS    := $(shell find lib templates examples works -name '*.d2' 2>/dev/null)
OUT_DIR := out
# tmp/ は、import の段数がファイル位置と違う図を build / watch / render.sh が
# 解決するときの作業領域。各実行は tmp/ 配下の自分のファイルまたはディレクトリだけを消す。
# 段数が一致する図は tmp/ を使わない。強制終了で残ったものは make clean が削除する。
TMP_DIR := tmp
FILE    ?= examples/pizza-delivery.d2
FMT     ?= svg

.PHONY: fmt check build buildpng watch clean help

## fmt:    全 .d2 ファイルを整形する
fmt:
	@for f in $(SRCS); do $(D2_CMD) fmt $$f && echo "fmt: $$f"; done

## check:  全 .d2 ファイルの構文を検証する (CI 用)
check:
	@status=0; \
	for f in $(SRCS); do $(D2_CMD) validate $$f || status=1; done; \
	exit $$status

## build:  テンプレート・サンプル・works の全 .d2 を out/ に SVG 出力する (子フォルダも対象)
##         @../lib の段数がディレクトリと一致する図はその場でコンパイルする
##         (一段: templates/ examples/ works/ 直下の @../lib、二段: examples/project/ の @../../lib)
##         一致しない図 (例: works/sub/foo.d2 がテンプレートの @../lib のまま) は
##         tmp/ の合う深さにシンボリックリンクを張ってからコンパイルする
build:
	@status=0; \
	for f in $$(find templates examples works -name '*.d2' 2>/dev/null); do \
		out=$(OUT_DIR)/$${f%.d2}.$(FMT); \
		mkdir -p $$(dirname "$$out"); \
		./scripts/d2-compile.sh "$$f" "$$out" && echo "build: $$out" || status=1; \
	done; \
	exit $$status

## buildpng:  build の PNG 出力版 (make buildpng)
buildpng:
	@$(MAKE) build FMT=png

## watch:  指定ファイルをライブプレビューする (make watch FILE=examples/foo.d2 / VS Code のポート転送で localhost:39981 を開く)
##         コンパイル位置は build と同じ (段数が違えば tmp/ のシンボリックリンク)。出力は out/<FILE から .d2 を除いたパス>.svg
watch:
	@out=$(OUT_DIR)/$(FILE:.d2=).svg; \
	mkdir -p $$(dirname "$$out"); \
	./scripts/d2-compile.sh "$(FILE)" "$$out" --watch --browser 0 --port 39981

## clean:  out/ と tmp/ を削除する (強制終了で残った stage も含む)
clean:
	rm -rf $(OUT_DIR) $(TMP_DIR)

## help:   Make ターゲットの一覧を表示する
help:
	@grep -E '^## ' $(MAKEFILE_LIST) | sed 's/^## //'

# d2 v0.9.0 以外では、対応バージョンと導入方法を表示して失敗する。
# 確認するバイナリは scripts/d2-flags.sh の D2_BIN。
# make D2= のときは、上の override で D2_BIN が先頭の語になっている。
# D2 のパスに空白は使えない。$(firstword) とレシピの展開が空白で分かれる。
# 親 make が確認済み (PDK_D2_VERSION_CHECKED=1) なら前提を足さない。
# レシピへも同じ変数を渡し、d2-compile.sh が二重に確認しない。
ifeq ($(PDK_D2_VERSION_CHECKED),1)
else
fmt check build buildpng watch: check-d2-version
endif
export PDK_D2_VERSION_CHECKED := 1
.PHONY: check-d2-version

## check-d2-version: 使う d2 (D2_BIN) が動作確認済みの v0.9.0 であることを確認する
check-d2-version:
	@./scripts/check-d2-version.sh "$(D2_BIN)"
