#!/usr/bin/env python3
"""単一の d2 バージョン環境で make check / make build / make buildpng (DIRS=all) と
scripts/svgcheck.py を実行し、結果を構造化 JSON と Artifact 用ディレクトリへ保存する。

make の既定の対象は works/ のみのため、kit 全体 (lib / templates / examples / works) を検証するには
DIRS=all を付ける (DIRS 未対応の旧バージョンの Makefile では単に無視されて全体が対象になる)。

コンパイル失敗や svgcheck の異常があっても途中で停止せず全ファイルを完走させ、
総合判定は compare_d2_results.py 側で一元的に行う。
"""
from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path
from typing import Any

PNG_MAGIC = b"\x89PNG\r\n\x1a\n"
SVGCHECK_KINDS = ("N-N", "N-C", "E-N", "E-T", "N-T", "T-T", "E-E", "E-O")

HEADER_RE = re.compile(r"^.*?: ノード (\d+) / コンテナ (\d+) / フロー (\d+)$")
CONT_RE = re.compile(
    r"^\s+CONT\s+(.+?)\s+x=(-?\d+(?:\.\d+)?)\s+y=(-?\d+(?:\.\d+)?)\s+"
    r"w=(-?\d+(?:\.\d+)?)\s+h=(-?\d+(?:\.\d+)?)$"
)
NODE_RE = re.compile(
    r"^\s+NODE\s+(.+?)\s+x=(-?\d+(?:\.\d+)?)\s+y=(-?\d+(?:\.\d+)?)\s+"
    r"w=(-?\d+(?:\.\d+)?)\s+h=(-?\d+(?:\.\d+)?)\s+"
    r"cx=(-?\d+(?:\.\d+)?)\s+cy=(-?\d+(?:\.\d+)?)$"
)
ISSUE_RE = re.compile(r"^\s+(N-N|N-C|E-N|E-T|N-T|T-T|E-E|E-O)\s{2}(.+)$")
SUMMARY_RE = re.compile(r"^\s+issues:\s+(\d+)")
CHECK_NG_RE = re.compile(r"^check:\s+NG\s+\((validate|compile)\)\s+(.+)$")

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
    timeout: int = 600,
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
        elapsed = round(time.monotonic() - start, 3)
        return {
            "command": cmd,
            "exit_code": proc.returncode,
            "stdout": proc.stdout,
            "stderr": proc.stderr,
            "timed_out": False,
            "duration_sec": elapsed,
        }
    except subprocess.TimeoutExpired as exc:
        elapsed = round(time.monotonic() - start, 3)
        stdout = exc.stdout.decode("utf-8", errors="replace") if isinstance(exc.stdout, bytes) else (exc.stdout or "")
        stderr = exc.stderr.decode("utf-8", errors="replace") if isinstance(exc.stderr, bytes) else (exc.stderr or "")
        return {
            "command": cmd,
            "exit_code": 124,
            "stdout": stdout,
            "stderr": (stderr + f"\n[TIMEOUT after {timeout}s]").strip(),
            "timed_out": True,
            "duration_sec": elapsed,
        }
    except FileNotFoundError as exc:
        elapsed = round(time.monotonic() - start, 3)
        return {
            "command": cmd,
            "exit_code": 127,
            "stdout": "",
            "stderr": str(exc),
            "timed_out": False,
            "duration_sec": elapsed,
        }


def find_diagrams(repo_dir: Path) -> list[str]:
    """Makefile の DIAGS (DIRS=all 指定時) と同じルールで対象 .d2 ファイルを列挙する。"""
    files: list[str] = []
    for root_name in ("templates", "examples", "works"):
        root = repo_dir / root_name
        if not root.exists():
            continue
        for path in root.rglob("*.d2"):
            if path.is_file():
                files.append(path.relative_to(repo_dir).as_posix())
    return sorted(files)


def is_valid_svg(path: Path) -> bool:
    if not path.is_file() or path.stat().st_size == 0:
        return False
    try:
        head = path.read_bytes()[:4096]
    except OSError:
        return False
    return b"<svg" in head


def is_valid_png(path: Path) -> bool:
    if not path.is_file() or path.stat().st_size < len(PNG_MAGIC):
        return False
    try:
        head = path.read_bytes()[: len(PNG_MAGIC)]
    except OSError:
        return False
    return head == PNG_MAGIC


def capture_single_compile_error(
    repo_dir: Path,
    rel_d2: str,
    fmt: str,
    env: dict[str, str],
) -> dict[str, Any]:
    """Makefile の build と同じ tmp/ 経由で単一ファイルをコンパイルし詳細エラーを回収する。"""
    tmp_dir = repo_dir / "tmp"
    tmp_dir.mkdir(parents=True, exist_ok=True)
    src_orig = repo_dir / rel_d2
    pid = os.getpid()
    tmp_src = tmp_dir / f"ci-diag-{pid}-{src_orig.name}"
    tmp_out = tmp_dir / f"ci-diag-{pid}-{src_orig.stem}.{fmt}"
    try:
        shutil.copy2(src_orig, tmp_src)
        cmd = [*D2_COMMON_ARGS, str(tmp_src.relative_to(repo_dir)), str(tmp_out.relative_to(repo_dir))]
        res = run_cmd(cmd, cwd=repo_dir, env=env, timeout=180)
        return {
            "exit_code": res["exit_code"],
            "timed_out": res["timed_out"],
            "stdout": res["stdout"],
            "stderr": res["stderr"],
            "duration_sec": res["duration_sec"],
        }
    finally:
        for p in (tmp_src, tmp_out):
            if p.exists():
                try:
                    p.unlink()
                except OSError:
                    pass
        try:
            tmp_dir.rmdir()
        except OSError:
            pass


def parse_svgcheck_output(stdout: str, stderr: str, exit_code: int) -> dict[str, Any]:
    counts: dict[str, int] | None = None
    boxes: dict[str, dict[str, Any]] = {}
    issues: list[dict[str, str]] = []
    issue_counts_by_kind = {k: 0 for k in SVGCHECK_KINDS}
    issue_total: int | None = None

    for line in stdout.splitlines():
        m = HEADER_RE.match(line)
        if m:
            counts = {
                "nodes": int(m.group(1)),
                "containers": int(m.group(2)),
                "edges": int(m.group(3)),
            }
            continue
        m = CONT_RE.match(line)
        if m:
            elem_id = m.group(1).strip()
            x, y, w, h = float(m.group(2)), float(m.group(3)), float(m.group(4)), float(m.group(5))
            boxes[elem_id] = {
                "kind": "CONT",
                "x": x,
                "y": y,
                "w": w,
                "h": h,
                "cx": round(x + w / 2.0, 2),
                "cy": round(y + h / 2.0, 2),
            }
            continue
        m = NODE_RE.match(line)
        if m:
            elem_id = m.group(1).strip()
            boxes[elem_id] = {
                "kind": "NODE",
                "x": float(m.group(2)),
                "y": float(m.group(3)),
                "w": float(m.group(4)),
                "h": float(m.group(5)),
                "cx": float(m.group(6)),
                "cy": float(m.group(7)),
            }
            continue
        m = ISSUE_RE.match(line)
        if m:
            kind, msg = m.group(1), m.group(2)
            issues.append({"kind": kind, "message": msg})
            issue_counts_by_kind[kind] = issue_counts_by_kind.get(kind, 0) + 1
            continue
        m = SUMMARY_RE.match(line)
        if m:
            issue_total = int(m.group(1))
            continue

    if issue_total is None:
        issue_total = len(issues)

    parse_ok = (exit_code in (0, 1)) and (counts is not None)
    return {
        "exit_code": exit_code,
        "parse_ok": parse_ok,
        "counts": counts,
        "boxes": boxes,
        "issues": issues,
        "issue_counts_by_kind": issue_counts_by_kind,
        "issue_total": issue_total,
        "stderr": stderr.strip(),
    }


def extract_make_check_failures(stdout: str, stderr: str) -> dict[str, list[str]]:
    failures: dict[str, list[str]] = {}
    for line in (stdout + "\n" + stderr).splitlines():
        m = CHECK_NG_RE.match(line.strip())
        if m:
            phase, target = m.group(1), m.group(2).strip()
            failures.setdefault(target, []).append(phase)
    return failures


def truncate_text(text: str, limit: int = 8000) -> str:
    if len(text) <= limit:
        return text
    return text[:limit] + f"\n... [truncated {len(text) - limit} chars]"


def main() -> int:
    parser = argparse.ArgumentParser(description="d2 1バージョン分のビルド・svgcheck 実行")
    parser.add_argument("--repo-dir", required=True, type=Path, help="検証対象 process-diagram-kit ディレクトリ")
    parser.add_argument("--out-dir", required=True, type=Path, help="結果 JSON・生成物出力先")
    parser.add_argument("--d2-version", required=True, help="期待する d2 バージョン文字列 (例: v0.9.0)")
    parser.add_argument("--config", required=True, type=Path, help=".github/d2-compat.json のパス")
    args = parser.parse_args()

    repo_dir = args.repo_dir.resolve()
    out_dir = args.out_dir.resolve()
    out_dir.mkdir(parents=True, exist_ok=True)

    # 設定ファイルの読み込み確認 (構文エラー早期検出)
    with args.config.open(encoding="utf-8") as f:
        _config = json.load(f)

    env = os.environ.copy()
    env["OMIT_VERSION"] = "true"

    # d2 実バージョン確認
    d2_ver_res = run_cmd(["d2", "--version"], cwd=repo_dir, env=env, timeout=30)
    detected_d2_version = (d2_ver_res["stdout"] or d2_ver_res["stderr"]).strip().splitlines()
    detected_d2_version_str = detected_d2_version[0] if detected_d2_version else "unknown"

    diagrams = find_diagrams(repo_dir)
    print(f"[run_d2_suite] d2={args.d2_version} (detected: {detected_d2_version_str}), diagrams={len(diagrams)}")

    # 事前クリーン (make の既定の対象は works/ のみのため、kit 全体を対象にする DIRS=all を付ける)
    run_cmd(["make", "clean", "DIRS=all"], cwd=repo_dir, env=env, timeout=60)

    # 1. make check
    print("[run_d2_suite] running: make check DIRS=all")
    check_res = run_cmd(["make", "check", "DIRS=all"], cwd=repo_dir, env=env, timeout=600)
    check_ng_map = extract_make_check_failures(check_res["stdout"], check_res["stderr"])

    # 2. make build (SVG)
    print("[run_d2_suite] running: make build DIRS=all")
    build_svg_res = run_cmd(["make", "build", "DIRS=all"], cwd=repo_dir, env=env, timeout=600)

    # 3. make buildpng (PNG)
    print("[run_d2_suite] running: make buildpng DIRS=all")
    build_png_res = run_cmd(["make", "buildpng", "DIRS=all"], cwd=repo_dir, env=env, timeout=600)

    # 4. ファイル別結果収集 & 失敗ファイル個別エラー採取 & svgcheck 実行
    svgcheck_script = repo_dir / "scripts" / "svgcheck.py"
    artifacts_out_dir = out_dir / "artifacts" / "out"
    if artifacts_out_dir.exists():
        shutil.rmtree(artifacts_out_dir)
    artifacts_out_dir.mkdir(parents=True, exist_ok=True)

    files_result: dict[str, Any] = {}
    for rel_d2 in diagrams:
        stem = rel_d2[:-3] if rel_d2.endswith(".d2") else rel_d2
        svg_rel = f"{stem}.svg"
        png_rel = f"{stem}.png"
        svg_path = repo_dir / "out" / svg_rel
        png_path = repo_dir / "out" / png_rel

        svg_ok = is_valid_svg(svg_path)
        png_ok = is_valid_png(png_path)

        svg_error: dict[str, Any] | None = None
        png_error: dict[str, Any] | None = None

        if not svg_ok:
            print(f"[run_d2_suite] SVG missing/invalid -> capturing detail error: {rel_d2}")
            svg_error = capture_single_compile_error(repo_dir, rel_d2, "svg", env)
        else:
            dst_svg = artifacts_out_dir / svg_rel
            dst_svg.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(svg_path, dst_svg)

        if not png_ok:
            print(f"[run_d2_suite] PNG missing/invalid -> capturing detail error: {rel_d2}")
            png_error = capture_single_compile_error(repo_dir, rel_d2, "png", env)
        else:
            dst_png = artifacts_out_dir / png_rel
            dst_png.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(png_path, dst_png)

        svgcheck_data: dict[str, Any] | None = None
        if svg_ok and svgcheck_script.is_file():
            sc_res = run_cmd(
                [sys.executable, str(svgcheck_script), "--boxes", "--edges", str(svg_path)],
                cwd=repo_dir,
                env=env,
                timeout=120,
            )
            svgcheck_data = parse_svgcheck_output(sc_res["stdout"], sc_res["stderr"], sc_res["exit_code"])

        files_result[rel_d2] = {
            "svg_rel": svg_rel,
            "png_rel": png_rel,
            "check_ng_phases": check_ng_map.get(rel_d2, []),
            "svg_ok": svg_ok,
            "png_ok": png_ok,
            "svg_size_bytes": svg_path.stat().st_size if svg_ok else 0,
            "png_size_bytes": png_path.stat().st_size if png_ok else 0,
            "svg_error": svg_error,
            "png_error": png_error,
            "svgcheck": svgcheck_data,
        }

    summary = {
        "requested_d2_version": args.d2_version,
        "detected_d2_version": detected_d2_version_str,
        "diagram_count": len(diagrams),
        "svg_ok_count": sum(1 for v in files_result.values() if v["svg_ok"]),
        "png_ok_count": sum(1 for v in files_result.values() if v["png_ok"]),
        "svg_fail_count": sum(1 for v in files_result.values() if not v["svg_ok"]),
        "png_fail_count": sum(1 for v in files_result.values() if not v["png_ok"]),
        "commands": {
            "make_check": {
                "exit_code": check_res["exit_code"],
                "timed_out": check_res["timed_out"],
                "duration_sec": check_res["duration_sec"],
                "ng_map": check_ng_map,
                "stdout": truncate_text(check_res["stdout"]),
                "stderr": truncate_text(check_res["stderr"]),
            },
            "make_build": {
                "exit_code": build_svg_res["exit_code"],
                "timed_out": build_svg_res["timed_out"],
                "duration_sec": build_svg_res["duration_sec"],
                "stdout": truncate_text(build_svg_res["stdout"]),
                "stderr": truncate_text(build_svg_res["stderr"]),
            },
            "make_buildpng": {
                "exit_code": build_png_res["exit_code"],
                "timed_out": build_png_res["timed_out"],
                "duration_sec": build_png_res["duration_sec"],
                "stdout": truncate_text(build_png_res["stdout"]),
                "stderr": truncate_text(build_png_res["stderr"]),
            },
        },
        "files": files_result,
    }

    result_path = out_dir / "suite_result.json"
    result_path.write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(
        f"[run_d2_suite] done: check={check_res['exit_code']}, "
        f"svg={summary['svg_ok_count']}/{summary['diagram_count']}, "
        f"png={summary['png_ok_count']}/{summary['diagram_count']} -> {result_path}"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
