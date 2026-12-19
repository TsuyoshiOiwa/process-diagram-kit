# 図内のすべての文字 (太字・斜体指定を含む) に同じ書体 (IPA ゴシック) を使う
D2      := d2 --layout=tala \
           --font-regular=./fonts/opentype/ipafont-gothic/ipag.ttf \
           --font-bold=./fonts/opentype/ipafont-gothic/ipag.ttf \
           --font-semibold=./fonts/opentype/ipafont-gothic/ipag.ttf \
           --font-italic=./fonts/opentype/ipafont-gothic/ipag.ttf
SRCS    := $(shell find lib templates examples works -name '*.d2' 2>/dev/null)
# 図 (コンパイル対象)。台帳から生成する component-list.d2 は図ではないので除外する
DIAGS   := $(shell find templates examples works -name '*.d2' ! -name 'component-list.d2' 2>/dev/null)
LEDGERS := $(shell find examples works -name 'component-list.md' 2>/dev/null)
OUT_DIR := out
TMP_DIR := tmp
FILE    ?= examples/pizza-delivery.d2
FMT     ?= svg

.PHONY: fmt check build buildpng ledger watch clean help

## fmt:    全 .d2 ファイルを整形する
fmt:
	@for f in $(SRCS); do $(D2) fmt $$f && echo "fmt: $$f"; done

## check:  全 .d2 ファイルを検証する (CI 用)
##         d2 validate は import・クラス・アイコンの解決を検証しないため、図はコンパイルも行う
##         図は build と同じく tmp/ 直下へコピーしてコンパイルする (@../lib の相対 import を解決するため)
check:
	@mkdir -p $(TMP_DIR); \
		trap 'rm -f $(TMP_DIR)/check-$$$$-*' EXIT; trap 'exit 130' INT TERM; \
		status=0; \
		for f in $(SRCS); do \
			msg=$$($(D2) validate $$f 2>&1) || { printf '%s\n' "$$msg" | grep -v '^info:' >&2; echo "check: NG (validate) $$f"; status=1; }; \
		done; \
		for f in $(DIAGS); do \
			src=$(TMP_DIR)/check-$$$$-$$(basename $$f); \
			cp $$f $$src; \
			$(D2) $$src /dev/null >/dev/null 2>&1 || { echo "check: NG (compile) $$f"; status=1; }; \
			rm -f $$src; \
		done; \
		rmdir $(TMP_DIR) 2>/dev/null || true; \
		[ $$status -eq 0 ] && echo "check: OK ($(words $(SRCS)) files)"; \
		exit $$status

## build:  テンプレート・サンプル・works の全 .d2 を out/ に SVG 出力する (子フォルダ再帰対応)
##         各ファイルを tmp/ 直下にコピーしてからビルドすることで @../lib の相対 import を解決する
##         先にソースが削除済みの古い成果物を掃除する
build:
	@mkdir -p $(TMP_DIR); \
		trap 'rm -f $(TMP_DIR)/build-$$$$-*' EXIT; trap 'exit 130' INT TERM; \
		find $(OUT_DIR)/templates $(OUT_DIR)/examples $(OUT_DIR)/works -type f \( -name '*.svg' -o -name '*.png' \) 2>/dev/null | while read -r o; do \
			s=$${o#$(OUT_DIR)/}; s=$${s%.*}.d2; [ -f "$$s" ] || { echo "stale: $$o"; rm -f "$$o"; }; \
		done; \
		find $(OUT_DIR)/templates $(OUT_DIR)/examples $(OUT_DIR)/works -mindepth 1 -type d -empty -delete 2>/dev/null || true; \
		status=0; \
		for f in $(DIAGS); do \
			src=$(TMP_DIR)/build-$$$$-$$(basename $$f); \
			cp $$f $$src; \
			out=$(OUT_DIR)/$${f%.d2}.$(FMT); \
			mkdir -p $$(dirname "$$out"); \
			$(D2) $$src $$out && echo "build: $$out" || status=1; \
			rm -f $$src; \
		done; \
		rmdir $(TMP_DIR) 2>/dev/null || true; \
		exit $$status

## buildpng:  build の PNG 出力版 (make buildpng)
buildpng:
	@$(MAKE) build FMT=png

## ledger:  台帳 (component-list.md) から要素定義 component-list.d2 と VS Code 用スニペット (.vscode/) を生成する
##          台帳はディレクトリごとに複数置ける (examples/ と works/ など)。すべての台帳を生成し、
##          スニペットは台帳ごとに .vscode/<dir>.component-list.code-snippets に出力する
##          台帳を編集したら実行する (build 時には自動生成しない。生成物は Git にコミットする)
ledger:
	@[ -n "$(LEDGERS)" ] || { echo "ledger: 台帳 (component-list.md) がありません"; exit 1; }
	@python3 scripts/ledgergen.py $(LEDGERS)

## watch:   指定ファイルをライブプレビューする (make watch FILE=examples/foo.d2 / VS Code のポート転送で localhost:39981 を開く)
##         実ファイルへのシンボリックリンクを tmp/ に張り (衝突回避のため PID 付き) import 解決と編集追跡を両立する
##         リンクは watch の終了時に削除される
watch:
	@mkdir -p $(TMP_DIR); \
		link=$(TMP_DIR)/watch-$$$$-$(notdir $(FILE)); \
		trap 'rm -f "$$link"; rmdir $(TMP_DIR) 2>/dev/null || true' EXIT; trap 'exit 130' INT TERM; \
		ln -sfn "$(CURDIR)/$(FILE)" "$$link"; \
		out=$(OUT_DIR)/$${FILE%.d2}.svg; \
		mkdir -p $$(dirname "$$out"); \
		$(D2) --watch --browser 0 --port 39981 "$$link" "$$out"

## clean:   生成物を削除する (out/ 配下と tmp/ の作業ファイル。稼働中の make watch のリンク tmp/watch-* は残す)
clean:
	rm -rf $(OUT_DIR)
	@find $(TMP_DIR) -mindepth 1 -maxdepth 1 -type f -delete 2>/dev/null || true; \
		rmdir $(TMP_DIR) 2>/dev/null || true

## help:    Make ターゲットの一覧を表示する
help:
	@grep -E '^## ' $(MAKEFILE_LIST) | sed 's/^## //'
