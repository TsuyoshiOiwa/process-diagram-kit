# 図内のすべての文字 (太字・斜体指定を含む) に同じ書体 (IPA ゴシック) を使う
D2      := d2 --layout=tala \
           --font-regular=./fonts/opentype/ipafont-gothic/ipag.ttf \
           --font-bold=./fonts/opentype/ipafont-gothic/ipag.ttf \
           --font-semibold=./fonts/opentype/ipafont-gothic/ipag.ttf \
           --font-italic=./fonts/opentype/ipafont-gothic/ipag.ttf
# 対象ディレクトリ (オプションなし = works/ のみ。作業者が図を作るフォルダ)
#   make check                        # works/ のみ
#   make check DIRS=all               # lib templates examples works (kit の開発・CI 向け)
#   make build DIRS="examples works"  # ディレクトリを個別に指定 (空白区切り)
# lib は fmt / check (validate) のみ対象とし、build / ledger / clean の対象にはしない
ALL_DIRS  := lib templates examples works
DIRS      ?= works
ifeq ($(strip $(DIRS)),)
  $(error DIRS に対象ディレクトリを指定してください (例: DIRS=all、DIRS="examples works"))
endif
ifeq ($(DIRS),all)
  # コマンドラインで指定された変数は Makefile 内の代入では書き換わらないため override を付ける
  override DIRS := $(ALL_DIRS)
endif
DIAG_DIRS := $(filter-out lib,$(DIRS))
SRCS      := $(shell find $(DIRS) -name '*.d2' 2>/dev/null)
# 図 (コンパイル対象)。台帳から生成する component-list.d2 は図ではないので除外する
# (find はパス指定がないとカレントディレクトリ全体を探すため、対象ディレクトリが空のときは shell を実行しない)
DIAGS     := $(if $(DIAG_DIRS),$(shell find $(DIAG_DIRS) -name '*.d2' ! -name 'component-list.d2' 2>/dev/null),)
LEDGERS   := $(if $(DIAG_DIRS),$(shell find $(DIAG_DIRS) -name 'component-list.json' 2>/dev/null),)
OUT_DIR   := out
OUT_DIRS  := $(addprefix $(OUT_DIR)/,$(DIAG_DIRS))
TMP_DIR   := tmp
FILE      ?=
FMT       ?= svg

.PHONY: fmt check build buildpng ledger watch clean help

## オプション: DIRS=<対象ディレクトリ> を指定する (既定: works。DIRS=all で lib templates examples works。kit の開発・CI は DIRS=all を指定する)

## fmt:    対象ディレクトリ (DIRS) 配下の .d2 ファイルを整形する (既定: works。全体は make fmt DIRS=all)
fmt:
	@[ -n "$(SRCS)" ] || echo "fmt: 対象の .d2 がありません (DIRS=$(DIRS))"
	@for f in $(SRCS); do $(D2) fmt $$f && echo "fmt: $$f"; done

## check:  対象ディレクトリ (DIRS) 配下の .d2 ファイルを検証する (既定: works。全体は make check DIRS=all)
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
		if [ $$status -eq 0 ]; then \
			if [ $(words $(SRCS)) -eq 0 ]; then echo "check: OK (0 files。対象の .d2 がありません: DIRS=$(DIRS))"; \
			else echo "check: OK ($(words $(SRCS)) files)"; fi; \
		fi; \
		exit $$status

## build:  対象ディレクトリ (DIRS) 配下の .d2 を out/ に SVG 出力する (既定: works。全体は make build DIRS=all)
##         各ファイルを tmp/ 直下にコピーしてからビルドすることで @../lib の相対 import を解決する
##         先にソースが削除済みの古い成果物を掃除する (対象ディレクトリの out/ 配下のみ。
##         find はパス指定がないとカレントディレクトリ全体を探すため、対象ディレクトリが空のときは掃除しない)
build:
	@mkdir -p $(TMP_DIR); \
		trap 'rm -f $(TMP_DIR)/build-$$$$-*' EXIT; trap 'exit 130' INT TERM; \
		if [ -n "$(DIAG_DIRS)" ]; then \
			find $(OUT_DIRS) -type f \( -name '*.svg' -o -name '*.png' \) 2>/dev/null | while read -r o; do \
				s=$${o#$(OUT_DIR)/}; s=$${s%.*}.d2; [ -f "$$s" ] || { echo "stale: $$o"; rm -f "$$o"; }; \
			done; \
			find $(OUT_DIRS) -mindepth 1 -type d -empty -delete 2>/dev/null || true; \
		fi; \
		[ -n "$(DIAGS)" ] || echo "build: 対象の .d2 がありません (DIRS=$(DIRS))"; \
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

## ledger:  台帳 (component-list.json) から要素定義 component-list.d2 と VS Code 用スニペット (.vscode/) を生成する
##          対象ディレクトリ (DIRS。既定: works) 配下の台帳を生成する (全体は make ledger DIRS=all)。
##          スニペットは台帳ごとに .vscode/<dir>.component-list.code-snippets に出力する
##          台帳を編集したら実行する (build 時には自動生成しない。生成物は Git にコミットする)
ledger:
	@[ -n "$(LEDGERS)" ] || { echo "ledger: 台帳 (component-list.json) がありません (DIRS=$(DIRS))"; exit 1; }
	@python3 scripts/ledgergen.py $(LEDGERS)

## watch:   指定ファイルをライブプレビューする (FILE= 必須。例: make watch FILE=works/foo.d2。
##          VS Code のポート転送で localhost:39981 を開く)
##          実ファイルへのシンボリックリンクを tmp/ に張り (衝突回避のため PID 付き) import 解決と編集追跡を両立する
##          リンクは watch の終了時に削除される
watch:
	@[ -n "$(FILE)" ] || { echo "watch: FILE=<file.d2> を指定してください (例: make watch FILE=works/foo.d2)"; exit 2; }
	@mkdir -p $(TMP_DIR); \
		link=$(TMP_DIR)/watch-$$$$-$(notdir $(FILE)); \
		trap 'rm -f "$$link"; rmdir $(TMP_DIR) 2>/dev/null || true' EXIT; trap 'exit 130' INT TERM; \
		ln -sfn "$(CURDIR)/$(FILE)" "$$link"; \
		out=$(OUT_DIR)/$${FILE%.d2}.svg; \
		mkdir -p $$(dirname "$$out"); \
		$(D2) --watch --browser 0 --port 39981 "$$link" "$$out"

## clean:   生成物を削除する (out/ の対象ディレクトリ (DIRS) 配下と tmp/ の作業ファイル。既定: works。全体は make clean DIRS=all。
##          稼働中の make watch のリンク tmp/watch-* は残す)
clean:
	@if [ -n "$(DIAG_DIRS)" ]; then rm -rf $(OUT_DIRS) || exit $$?; fi; rmdir $(OUT_DIR) 2>/dev/null || true
	@find $(TMP_DIR) -mindepth 1 -maxdepth 1 -type f -delete 2>/dev/null || true; \
		rmdir $(TMP_DIR) 2>/dev/null || true

## help:    Make ターゲットの一覧を表示する
help:
	@grep -E '^## ' $(MAKEFILE_LIST) | sed 's/^## //'
