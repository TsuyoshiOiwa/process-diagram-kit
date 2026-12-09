# レイアウトとフォントの定義は scripts/d2-flags.sh（d2-compile.sh と共有）
D2_LAYOUT := $(shell awk -F= '/^D2_LAYOUT=/{print $$2}' scripts/d2-flags.sh)
D2_FONT   := $(shell awk -F= '/^D2_FONT=/{print $$2}' scripts/d2-flags.sh)
D2        := d2 --layout=$(D2_LAYOUT) --font-regular=$(D2_FONT)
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
	@for f in $(SRCS); do $(D2) fmt $$f && echo "fmt: $$f"; done

## check:  全 .d2 ファイルの構文を検証する (CI 用)
check:
	@status=0; \
	for f in $(SRCS); do $(D2) validate $$f || status=1; done; \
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
