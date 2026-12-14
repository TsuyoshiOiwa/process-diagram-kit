#!/usr/bin/env python3
"""対象リポジトリの scripts/ 配下にある全スクリプトを実行検証し、
scripts_result.json へ出力する。

検証対象:
  1. scripts/ 配下の全スクリプトがカバーされていること (新規スクリプト追加時の漏れ検知)
  2. scripts/render.sh   : SVG/PNG 生成・有効性・tmp クリーンアップ・svgcheck 読取確認
  3. scripts/svgcheck.py : 全生成 SVG でのパース無異常・主要オプション・異常系 exit 2
  4. scripts/d2setpos.py : 挿入/置換/ブロック形式/複数行文字列/ペア検証/--unset 警告・
                           編集後の d2 fmt + d2 コンパイル + svgcheck 結合検証

いずれかの検証が失敗しても最後まで実行して JSON を書き出し exit 0 で終了する
(総合 NG 判定は compare_d2_results.py 側で一元管理する)。
"""
from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path
from typing import Any

PNG_MAGIC = b"\x89PNG\r\n\x1a\n"
COVERED_SCRIPTS = {"render.sh", "svgcheck.py", "d2setpos.py"}
IGNORED_EXTENSIONS = {".md", ".txt", ".json", ".yaml", ".yml", ".pyc", ".pyo"}
BOX_NODE_RE = re.compile(r"^\s+NODE\s+(.+?)\s+x=")

D2_COMMON_ARGS = [
    "d2",
    "--layout=tala",
    "--font-regular=./fonts/opentype/ipafont-gothic/ipag.ttf",
    "--font-bold=./fonts/opentype/ipafont-gothic/ipag.ttf",
    "--font-semibold=./fonts/opentype/ipafont-gothic/ipag.ttf",
    "--font-italic=./fonts/opentype/ipafont-gothic/ipag.ttf",
]


def run_cmd(
    cmd: list[str],
    cwd: Path,
    env: dict[str, str] | None = None,
    timeout: int = 180,
) -> dict[str, Any]:
    start = time.monotonic()
    try:
        proc = subprocess.run(
            cmd,
            cwd=str(cwd),
            env=env,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=timeout,
        )
        return {
            "exit_code": proc.returncode,
            "stdout": proc.stdout,
            "stderr": proc.stderr,
            "timed_out": False,
            "duration_sec": round(time.monotonic() - start, 3),
        }
    except subprocess.TimeoutExpired as exc:
        stdout = exc.stdout.decode("utf-8", errors="replace") if isinstance(exc.stdout, bytes) else (exc.stdout or "")
        stderr = exc.stderr.decode("utf-8", errors="replace") if isinstance(exc.stderr, bytes) else (exc.stderr or "")
        return {
            "exit_code": 124,
            "stdout": stdout,
            "stderr": (stderr + f"\n[TIMEOUT after {timeout}s]").strip(),
            "timed_out": True,
            "duration_sec": round(time.monotonic() - start, 3),
        }
    except Exception as exc:  # noqa: BLE001
        return {
            "exit_code": 127,
            "stdout": "",
            "stderr": repr(exc),
            "timed_out": False,
            "duration_sec": round(time.monotonic() - start, 3),
        }


def short(text: str, limit: int = 600) -> str:
    lines = [
        ln for ln in (text or "").splitlines()
        if not ln.startswith("info: font ") and ln.strip()
    ]
    cleaned = "\n".join(lines).strip() or (text or "").strip()
    if len(cleaned) <= limit:
        return cleaned
    return cleaned[:limit] + f"... [+{len(cleaned) - limit} chars]"


def discover_repo_scripts(repo_dir: Path) -> list[str]:
    scripts_dir = repo_dir / "scripts"
    if not scripts_dir.is_dir():
        return []
    found: list[str] = []
    for p in sorted(scripts_dir.rglob("*")):
        if not p.is_file():
            continue
        rel = p.relative_to(scripts_dir).as_posix()
        if any(part.startswith(".") or part == "__pycache__" for part in Path(rel).parts):
            continue
        if p.suffix.lower() in IGNORED_EXTENSIONS:
            continue
        is_script_ext = p.suffix.lower() in {".py", ".sh", ".bash", ".rb", ".pl", ".js", ".mjs"}
        is_exec = os.access(p, os.X_OK)
        if is_script_ext or is_exec:
            found.append(rel)
    return found


def copy_sandbox_repo(repo_dir: Path, dst_dir: Path) -> None:
    """render.sh / d2setpos.py 検証用のクリーンな作業コピーを作成する。"""
    for name in ("lib", "fonts", "templates", "examples", "scripts", "Makefile"):
        src = repo_dir / name
        if not src.exists():
            continue
        dst = dst_dir / name
        if src.is_dir():
            shutil.copytree(src, dst, ignore=shutil.ignore_patterns("__pycache__", "*.pyc"))
        else:
            shutil.copy2(src, dst)
    (dst_dir / "works").mkdir(exist_ok=True)


def add_check(
    checks: list[dict[str, Any]],
    script: str,
    case: str,
    passed: bool,
    detail: str,
    exit_code: int | None = None,
) -> None:
    checks.append(
        {
            "script": script,
            "case": case,
            "passed": bool(passed),
            "detail": detail,
            "exit_code": exit_code,
        }
    )


def test_coverage(repo_dir: Path, config: dict[str, Any], checks: list[dict[str, Any]]) -> list[str]:
    discovered = discover_repo_scripts(repo_dir)
    uncovered = [s for s in discovered if s not in COVERED_SCRIPTS]
    require_all = bool(config.get("scripts_check", {}).get("require_all_scripts_covered", True))
    if not uncovered:
        add_check(
            checks,
            "coverage",
            "all_scripts_covered",
            True,
            f"scripts/ 内の全 {len(discovered)} 件をカバー済み: {', '.join(discovered)}",
        )
    else:
        add_check(
            checks,
            "coverage",
            "all_scripts_covered",
            not require_all,
            f"未検証スクリプトを検出: {', '.join(uncovered)} (require_all_scripts_covered={require_all})",
        )
    return discovered


def test_render_sh(repo_dir: Path, config: dict[str, Any], env: dict[str, str], checks: list[dict[str, Any]]) -> None:
    target = config.get("scripts_check", {}).get("render_target", "templates/process.d2")
    render_script = repo_dir / "scripts" / "render.sh"
    if not render_script.is_file():
        add_check(checks, "render.sh", "exists", False, "scripts/render.sh が見つかりません")
        return

    with tempfile.TemporaryDirectory(prefix="pdk-render-test-") as td:
        sandbox = Path(td) / "repo"
        copy_sandbox_repo(repo_dir, sandbox)
        stem = target[:-3] if target.endswith(".d2") else target

        # 1. SVG 出力
        res_svg = run_cmd(["bash", "scripts/render.sh", target, "svg"], cwd=sandbox, env=env)
        out_svg = sandbox / "out" / f"{stem}.svg"
        svg_valid = (
            res_svg["exit_code"] == 0
            and out_svg.is_file()
            and out_svg.stat().st_size > 0
            and b"<svg" in out_svg.read_bytes()[:4096]
        )
        leftover_svg = list((sandbox / "tmp").glob("render-*")) if (sandbox / "tmp").exists() else []
        add_check(
            checks,
            "render.sh",
            "render_svg",
            svg_valid and not leftover_svg,
            (
                f"exit={res_svg['exit_code']}, out_exists={out_svg.is_file()}, "
                f"size={out_svg.stat().st_size if out_svg.is_file() else 0}, "
                f"tmp_leftover={len(leftover_svg)}"
                + (f", stderr={short(res_svg['stderr'])}" if res_svg["stderr"].strip() else "")
            ),
            exit_code=res_svg["exit_code"],
        )

        # 2. PNG 出力
        res_png = run_cmd(["bash", "scripts/render.sh", target, "png"], cwd=sandbox, env=env)
        out_png = sandbox / "out" / f"{stem}.png"
        png_valid = (
            res_png["exit_code"] == 0
            and out_png.is_file()
            and out_png.stat().st_size >= len(PNG_MAGIC)
            and out_png.read_bytes()[: len(PNG_MAGIC)] == PNG_MAGIC
        )
        leftover_png = list((sandbox / "tmp").glob("render-*")) if (sandbox / "tmp").exists() else []
        add_check(
            checks,
            "render.sh",
            "render_png",
            png_valid and not leftover_png,
            (
                f"exit={res_png['exit_code']}, out_exists={out_png.is_file()}, "
                f"size={out_png.stat().st_size if out_png.is_file() else 0}, "
                f"tmp_leftover={len(leftover_png)}"
                + (f", stderr={short(res_png['stderr'])}" if res_png["stderr"].strip() else "")
            ),
            exit_code=res_png["exit_code"],
        )

        # 3. 出力 SVG を svgcheck.py で読取可能か
        if svg_valid and (sandbox / "scripts" / "svgcheck.py").is_file():
            sc = run_cmd([sys.executable, "scripts/svgcheck.py", str(out_svg)], cwd=sandbox, env=env)
            add_check(
                checks,
                "render.sh",
                "output_svg_parseable_by_svgcheck",
                sc["exit_code"] in (0, 1) and "ノード " in sc["stdout"],
                f"svgcheck exit={sc['exit_code']}, out={short(sc['stdout'] or sc['stderr'], 200)}",
                exit_code=sc["exit_code"],
            )
        else:
            add_check(
                checks,
                "render.sh",
                "output_svg_parseable_by_svgcheck",
                False,
                "SVG 生成失敗のため検証不可",
            )


def test_svgcheck_py(
    repo_dir: Path,
    svg_dir: Path,
    env: dict[str, str],
    checks: list[dict[str, Any]],
) -> None:
    script = repo_dir / "scripts" / "svgcheck.py"
    if not script.is_file():
        add_check(checks, "svgcheck.py", "exists", False, "scripts/svgcheck.py が見つかりません")
        return

    # 1. --help
    res_help = run_cmd([sys.executable, str(script), "--help"], cwd=repo_dir, env=env)
    add_check(
        checks,
        "svgcheck.py",
        "cli_help",
        res_help["exit_code"] == 0 and "usage:" in res_help["stdout"],
        f"exit={res_help['exit_code']}",
        exit_code=res_help["exit_code"],
    )

    # 2. 不正オプションで exit 2
    res_bad = run_cmd([sys.executable, str(script), "--unknown-option"], cwd=repo_dir, env=env)
    add_check(
        checks,
        "svgcheck.py",
        "invalid_option_returns_2",
        res_bad["exit_code"] == 2,
        f"exit={res_bad['exit_code']}, stderr={short(res_bad['stderr'], 150)}",
        exit_code=res_bad["exit_code"],
    )

    # 3. 生成済み全 SVG でパース異常 (exit 2) が起きないこと
    svgs = sorted(svg_dir.rglob("*.svg")) if svg_dir.is_dir() else []
    if not svgs:
        add_check(
            checks,
            "svgcheck.py",
            "parse_all_generated_svgs",
            False,
            f"生成済み SVG が 0 件のため実 SVG 検証不可 (svg_dir={svg_dir})",
        )
        add_check(
            checks,
            "svgcheck.py",
            "cli_options_on_generated_svg",
            False,
            "生成済み SVG が 0 件のためオプション検証不可",
        )
        return

    res_all = run_cmd([sys.executable, str(script), *[str(p) for p in svgs]], cwd=repo_dir, env=env)
    all_ok = res_all["exit_code"] in (0, 1) and "ERROR " not in res_all["stderr"]
    add_check(
        checks,
        "svgcheck.py",
        "parse_all_generated_svgs",
        all_ok,
        (
            f"svgs={len(svgs)}, exit={res_all['exit_code']}"
            + (f", stderr={short(res_all['stderr'], 300)}" if res_all["stderr"].strip() else "")
        ),
        exit_code=res_all["exit_code"],
    )

    # 4. 代表 SVG で --boxes / --edges / --kinds / --align / --all を検証
    sample_svg = next((p for p in svgs if p.name == "process.svg"), svgs[0])
    res_boxes = run_cmd([sys.executable, str(script), str(sample_svg), "--boxes"], cwd=repo_dir, env=env)
    res_edges = run_cmd([sys.executable, str(script), str(sample_svg), "--edges"], cwd=repo_dir, env=env)
    res_kinds = run_cmd([sys.executable, str(script), str(sample_svg), "--kinds", "N-N,E-E"], cwd=repo_dir, env=env)

    nodes = [m.group(1).strip() for line in res_boxes["stdout"].splitlines() if (m := BOX_NODE_RE.match(line))]
    align_ok = True
    align_detail = "nodes<2 (skip align)"
    if len(nodes) >= 2:
        res_align = run_cmd(
            [sys.executable, str(script), str(sample_svg), "--align", f"{nodes[0]},{nodes[1]}", "--all"],
            cwd=repo_dir,
            env=env,
        )
        align_ok = res_align["exit_code"] in (0, 1) and "ALGN" in res_align["stdout"]
        align_detail = f"align({nodes[0]},{nodes[1]}) exit={res_align['exit_code']}"

    opts_ok = (
        res_boxes["exit_code"] in (0, 1)
        and ("NODE " in res_boxes["stdout"] or "CONT " in res_boxes["stdout"])
        and res_edges["exit_code"] in (0, 1)
        and "EDGE " in res_edges["stdout"]
        and res_kinds["exit_code"] in (0, 1)
        and align_ok
    )
    add_check(
        checks,
        "svgcheck.py",
        "cli_options_on_generated_svg",
        opts_ok,
        (
            f"sample={sample_svg.name}, boxes={res_boxes['exit_code']}, "
            f"edges={res_edges['exit_code']}, kinds={res_kinds['exit_code']}, {align_detail}"
        ),
    )


def test_d2setpos_py(
    repo_dir: Path,
    config: dict[str, Any],
    env: dict[str, str],
    checks: list[dict[str, Any]],
) -> None:
    script = repo_dir / "scripts" / "d2setpos.py"
    if not script.is_file():
        add_check(checks, "d2setpos.py", "exists", False, "scripts/d2setpos.py が見つかりません")
        return

    target_rel = config.get("scripts_check", {}).get("d2setpos_target", "templates/process.d2")

    with tempfile.TemporaryDirectory(prefix="pdk-setpos-test-") as td:
        sandbox = Path(td) / "repo"
        copy_sandbox_repo(repo_dir, sandbox)
        sample = sandbox / target_rel
        sandbox_script = sandbox / "scripts" / "d2setpos.py"

        if not sample.is_file():
            add_check(checks, "d2setpos.py", "target_exists", False, f"対象ファイルが見つかりません: {target_rel}")
            return

        # 1. 片側のみ指定時の事前検証エラー (exit 1 & ファイル未変更)
        before_bytes = sample.read_bytes()
        res_half = run_cmd([sys.executable, str(sandbox_script), str(sample), "TSK-000002.top=50"], cwd=sandbox, env=env)
        unchanged = sample.read_bytes() == before_bytes
        add_check(
            checks,
            "d2setpos.py",
            "reject_single_axis_without_writing",
            res_half["exit_code"] == 1 and unchanged and "requires both top and left" in res_half["stderr"],
            f"exit={res_half['exit_code']}, unchanged={unchanged}, stderr={short(res_half['stderr'], 150)}",
            exit_code=res_half["exit_code"],
        )

        # 2. 新規挿入 (外側記法) + 既存ブロック内置換 (レーン1.top)
        res_ins = run_cmd(
            [
                sys.executable,
                str(sandbox_script),
                str(sample),
                "TSK-000001.top=120",
                "TSK-000001.left=240",
                "レーン1.top=10",
            ],
            cwd=sandbox,
            env=env,
        )
        txt_ins = sample.read_text(encoding="utf-8")
        ins_ok = (
            res_ins["exit_code"] == 0
            and "TSK-000001.top: 120" in txt_ins
            and "TSK-000001.left: 240" in txt_ins
            and re.search(r"^\s+top:\s*10\s*$", txt_ins, re.M) is not None
        )
        add_check(
            checks,
            "d2setpos.py",
            "insert_and_block_replace",
            ins_ok,
            f"exit={res_ins['exit_code']}, stdout={short(res_ins['stdout'], 200)}",
            exit_code=res_ins["exit_code"],
        )

        # 3. 既存外側プロパティの置換 (重複行が増えないこと)
        res_rep = run_cmd(
            [sys.executable, str(sandbox_script), str(sample), "TSK-000001.top=180", "TSK-000001.left=300"],
            cwd=sandbox,
            env=env,
        )
        txt_rep = sample.read_text(encoding="utf-8")
        rep_ok = (
            res_rep["exit_code"] == 0
            and len(re.findall(r"TSK-000001\.top:", txt_rep)) == 1
            and "TSK-000001.top: 180" in txt_rep
            and "TSK-000001.left: 300" in txt_rep
        )
        add_check(
            checks,
            "d2setpos.py",
            "replace_existing_outer_props",
            rep_ok,
            f"exit={res_rep['exit_code']}, top_count={len(re.findall(r'TSK-000001\.top:', txt_rep))}",
            exit_code=res_rep["exit_code"],
        )

        # 4. 対象 d2 との結合検証: d2 fmt → 再置換 → d2 コンパイル → svgcheck --boxes
        res_fmt = run_cmd(["d2", "fmt", str(sample)], cwd=sandbox, env=env)
        res_reedit = run_cmd(
            [sys.executable, str(sandbox_script), str(sample), "TSK-000001.top=200"],
            cwd=sandbox,
            env=env,
        )
        tmp_dir = sandbox / "tmp"
        tmp_dir.mkdir(exist_ok=True)
        tmp_d2 = tmp_dir / "setpos-integration.d2"
        tmp_svg = tmp_dir / "setpos-integration.svg"
        shutil.copy2(sample, tmp_d2)
        res_compile = run_cmd(
            [*D2_COMMON_ARGS, str(tmp_d2.relative_to(sandbox)), str(tmp_svg.relative_to(sandbox))],
            cwd=sandbox,
            env=env,
        )
        sc_ok = False
        sc_exit = None
        if res_compile["exit_code"] == 0 and tmp_svg.is_file():
            res_sc = run_cmd(
                [sys.executable, str(sandbox / "scripts" / "svgcheck.py"), "--boxes", str(tmp_svg)],
                cwd=sandbox,
                env=env,
            )
            sc_exit = res_sc["exit_code"]
            sc_ok = sc_exit in (0, 1) and "TSK-000001" in res_sc["stdout"]

        integ_ok = (
            res_fmt["exit_code"] == 0
            and res_reedit["exit_code"] == 0
            and res_compile["exit_code"] == 0
            and sc_ok
        )
        add_check(
            checks,
            "d2setpos.py",
            "d2_fmt_compile_svgcheck_integration",
            integ_ok,
            (
                f"d2_fmt={res_fmt['exit_code']}, reedit={res_reedit['exit_code']}, "
                f"d2_compile={res_compile['exit_code']}, svgcheck={sc_exit}"
                + (f", compile_err={short(res_compile['stderr'], 250)}" if res_compile["exit_code"] != 0 else "")
            ),
            exit_code=res_compile["exit_code"],
        )

        # 5. --unset の片残り警告とペア削除
        res_unset1 = run_cmd(
            [sys.executable, str(sandbox_script), str(sample), "--unset", "TSK-000001.top"],
            cwd=sandbox,
            env=env,
        )
        res_unset2 = run_cmd(
            [sys.executable, str(sandbox_script), str(sample), "--unset", "TSK-000001.left"],
            cwd=sandbox,
            env=env,
        )
        txt_unset = sample.read_text(encoding="utf-8")
        unset_ok = (
            res_unset1["exit_code"] == 0
            and "warning:" in res_unset1["stderr"]
            and res_unset2["exit_code"] == 0
            and "warning:" not in res_unset2["stderr"]
            and "TSK-000001.top:" not in txt_unset
            and "TSK-000001.left:" not in txt_unset
        )
        add_check(
            checks,
            "d2setpos.py",
            "unset_warning_and_cleanup",
            unset_ok,
            f"unset1={res_unset1['exit_code']}(warn={'warning:' in res_unset1['stderr']}), unset2={res_unset2['exit_code']}",
            exit_code=res_unset2["exit_code"],
        )

        # 6. ブロック形式・複数行文字列ブロック・エッジ除外の境界ケース検証
        fixture = sandbox / "works" / "fixture-setpos.d2"
        fixture.write_text(
            "\n".join(
                [
                    "box: {",
                    "  label: Box",
                    "}",
                    "note: |md",
                    "  # Title",
                    "  box.top: 999",
                    "|",
                    "box -> note",
                    "",
                ]
            ),
            encoding="utf-8",
        )
        res_fix = run_cmd(
            [
                sys.executable,
                str(sandbox_script),
                str(fixture),
                "box.top=10",
                "box.left=20",
                "note.top=30",
                "note.left=40",
            ],
            cwd=sandbox,
            env=env,
        )
        fix_lines = fixture.read_text(encoding="utf-8").splitlines()
        # box.top/left は "}" の直後 (note の前)、note.top/left は "|" の直後 ("box -> note" の前) に入ること
        try:
            idx_brace = fix_lines.index("}")
            idx_pipe = fix_lines.index("|")
            idx_edge = fix_lines.index("box -> note")
            idx_btop = fix_lines.index("box.top: 10")
            idx_bleft = fix_lines.index("box.left: 20")
            idx_ntop = fix_lines.index("note.top: 30")
            idx_nleft = fix_lines.index("note.left: 40")
            order_ok = (
                res_fix["exit_code"] == 0
                and idx_brace < idx_btop < idx_bleft < idx_pipe
                and idx_pipe < idx_ntop < idx_nleft < idx_edge
            )
            detail = f"exit={res_fix['exit_code']}, indices=(brace={idx_brace}, btop={idx_btop}, pipe={idx_pipe}, ntop={idx_ntop}, edge={idx_edge})"
        except ValueError as exc:
            order_ok = False
            detail = f"exit={res_fix['exit_code']}, missing expected line: {exc}, lines={fix_lines}"
        add_check(
            checks,
            "d2setpos.py",
            "block_multiline_edge_insertion_positions",
            order_ok,
            detail,
            exit_code=res_fix["exit_code"],
        )


def main() -> int:
    parser = argparse.ArgumentParser(description="scripts/ 配下の全スクリプト動作検証")
    parser.add_argument("--repo-dir", required=True, type=Path, help="検証対象リポジトリディレクトリ")
    parser.add_argument("--out-dir", required=True, type=Path, help="結果 JSON 出力先")
    parser.add_argument("--config", required=True, type=Path, help=".github/d2-compat.json のパス")
    parser.add_argument("--svg-dir", required=True, type=Path, help="run_d2_suite.py が出力した SVG ルートディレクトリ")
    args = parser.parse_args()

    repo_dir = args.repo_dir.resolve()
    out_dir = args.out_dir.resolve()
    svg_dir = args.svg_dir.resolve()
    out_dir.mkdir(parents=True, exist_ok=True)

    with args.config.open(encoding="utf-8") as f:
        config = json.load(f)

    env = os.environ.copy()
    env["OMIT_VERSION"] = "true"

    checks: list[dict[str, Any]] = []
    discovered = test_coverage(repo_dir, config, checks)
    test_render_sh(repo_dir, config, env, checks)
    test_svgcheck_py(repo_dir, svg_dir, env, checks)
    test_d2setpos_py(repo_dir, config, env, checks)

    passed_count = sum(1 for c in checks if c["passed"])
    failed_count = len(checks) - passed_count
    result = {
        "discovered_scripts": discovered,
        "covered_scripts": sorted(COVERED_SCRIPTS),
        "total_checks": len(checks),
        "passed_checks": passed_count,
        "failed_checks": failed_count,
        "all_passed": failed_count == 0,
        "checks": checks,
    }

    result_path = out_dir / "scripts_result.json"
    result_path.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"[test_repo_scripts] done: {passed_count}/{len(checks)} passed (failed={failed_count}) -> {result_path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
