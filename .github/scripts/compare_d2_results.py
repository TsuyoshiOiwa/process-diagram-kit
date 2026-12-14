#!/usr/bin/env python3
"""baseline と target の検証結果 (suite_result.json / scripts_result.json / PNG) を比較し、
以下を --out-dir に生成する:
  - summary.json       : 全比較データ・判定・メタデータ
  - report.html        : ブラウザ閲覧用の比較レポート (比較 PNG ギャラリー付き)
  - diff_images/*.png  : Baseline / Target / Diff (赤強調) の 3 枚並び比較画像
  - step_summary.md    : GitHub Actions Job Summary 用 Markdown
  - issue_body.md      : GitHub Issue 本文用 Markdown (末尾にメタデータ HTML コメント付き)
  - issue_comment.md   : 既存 Issue 更新時に追記する履歴コメント用 Markdown
"""
from __future__ import annotations

import argparse
import html
import json
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

try:
    from PIL import Image, ImageChops, ImageDraw, ImageFont
except ImportError as exc:
    print(f"error: Pillow is required for PNG comparison ({exc}). Install with: pip install pillow", file=sys.stderr)
    sys.exit(2)

Image.MAX_IMAGE_PIXELS = None

SVGCHECK_KINDS = ("N-N", "N-C", "E-N", "E-T", "N-T", "T-T", "E-E", "E-O")
VERDICT_ORDER = {"OK": 0, "WARN": 1, "NG": 2}
VERDICT_BADGE = {"OK": "✅ OK", "WARN": "⚠️ WARN", "NG": "❌ NG"}
MAX_ISSUE_BODY_CHARS = 60000


def worse_verdict(a: str, b: str) -> str:
    return a if VERDICT_ORDER[a] >= VERDICT_ORDER[b] else b


def safe_filename(rel_path: str) -> str:
    return rel_path.replace("/", "__").replace("\\", "__").removesuffix(".d2")


def short_text(text: str, limit: int = 1200) -> str:
    lines = [
        ln for ln in (text or "").splitlines()
        if not ln.startswith("info: font ")
    ]
    cleaned = "\n".join(lines).strip() or (text or "").strip()
    if len(cleaned) <= limit:
        return cleaned
    return cleaned[:limit] + f"\n... [truncated {len(cleaned) - limit} chars]"


def load_json(path: Path) -> dict[str, Any]:
    with path.open(encoding="utf-8") as f:
        return json.load(f)


def compare_png_pair(
    base_png: Path,
    targ_png: Path,
    png_cfg: dict[str, Any],
    diff_out_path: Path,
    base_label: str,
    targ_label: str,
) -> dict[str, Any]:
    tol = int(png_cfg["channel_tolerance"])
    warn_pct = float(png_cfg["diff_ratio_warn_percent"])
    fail_pct = float(png_cfg["diff_ratio_fail_percent"])
    size_tol = int(png_cfg["size_diff_tolerance_px"])
    gen_above = float(png_cfg["generate_diff_image_above_percent"])

    with Image.open(base_png) as im_b_raw, Image.open(targ_png) as im_t_raw:
        im_b = im_b_raw.convert("RGBA")
        im_t = im_t_raw.convert("RGBA")

    bw, bh = im_b.size
    tw, th = im_t.size
    dw, dh = abs(tw - bw), abs(th - bh)
    max_size_diff = max(dw, dh)

    cw, ch = max(bw, tw), max(bh, th)
    canvas_b = Image.new("RGBA", (cw, ch), (255, 255, 255, 255))
    canvas_t = Image.new("RGBA", (cw, ch), (255, 255, 255, 255))
    canvas_b.paste(im_b, (0, 0))
    canvas_t.paste(im_t, (0, 0))

    diff_rgba = ImageChops.difference(canvas_b, canvas_t)
    r, g, b, a = diff_rgba.split()
    max_ch_diff = ImageChops.lighter(ImageChops.lighter(r, g), ImageChops.lighter(b, a))
    lut = [255 if v > tol else 0 for v in range(256)]
    mask = max_ch_diff.point(lut)

    # サイズが異なる場合、片方にしか存在しない領域は白余白であっても差分ピクセルに含める
    if (bw, bh) != (tw, th):
        oob = Image.new("L", (cw, ch), 255)
        draw_oob = ImageDraw.Draw(oob)
        min_w, min_h = min(bw, tw), min(bh, th)
        if min_w > 0 and min_h > 0:
            draw_oob.rectangle([0, 0, min_w - 1, min_h - 1], fill=0)
        mask = ImageChops.lighter(mask, oob)

    total_pixels = cw * ch
    diff_pixels = int(mask.histogram()[255]) if total_pixels > 0 else 0
    diff_ratio_pct = round((diff_pixels / total_pixels) * 100.0, 4) if total_pixels > 0 else 0.0

    reasons: list[str] = []
    verdict = "OK"
    if max_size_diff > size_tol:
        verdict = worse_verdict(verdict, "NG")
        reasons.append(f"サイズ差 {bw}x{bh} -> {tw}x{th} (最大差 {max_size_diff}px > 許容 {size_tol}px)")
    if diff_ratio_pct > fail_pct:
        verdict = worse_verdict(verdict, "NG")
        reasons.append(f"PNG 差分率 {diff_ratio_pct:.4f}% > fail しきい値 {fail_pct}%")
    elif diff_ratio_pct > warn_pct:
        verdict = worse_verdict(verdict, "WARN")
        reasons.append(f"PNG 差分率 {diff_ratio_pct:.4f}% > warn しきい値 {warn_pct}%")

    diff_image_rel: str | None = None
    if diff_ratio_pct > gen_above or max_size_diff > 0:
        diff_out_path.parent.mkdir(parents=True, exist_ok=True)
        # 右側 Diff パネル: target を薄めた上に差分ピクセルを赤で強調
        white_bg = Image.new("RGBA", (cw, ch), (255, 255, 255, 255))
        faded = Image.blend(canvas_t, white_bg, 0.72)
        red_overlay = Image.new("RGBA", (cw, ch), (220, 38, 38, 255))
        diff_panel = Image.composite(red_overlay, faded, mask)

        font_size = max(20, min(64, cw // 45))
        try:
            header_font = ImageFont.load_default(size=font_size)
        except TypeError:
            header_font = ImageFont.load_default()
        header_h = font_size + 24
        gap = max(8, cw // 200)
        total_w = cw * 3 + gap * 2
        total_h = header_h + ch
        combined = Image.new("RGB", (total_w, total_h), (243, 244, 246))
        draw = ImageDraw.Draw(combined)

        panels = [
            (0, canvas_b.convert("RGB"), f"Baseline ({base_label}) {bw}x{bh}"),
            (cw + gap, canvas_t.convert("RGB"), f"Target ({targ_label}) {tw}x{th}"),
            ((cw + gap) * 2, diff_panel.convert("RGB"), f"Diff: {diff_ratio_pct:.4f}% (tol={tol})"),
        ]
        for x0, img_p, title in panels:
            draw.rectangle([x0, 0, x0 + cw - 1, header_h - 1], fill=(31, 41, 55))
            draw.text((x0 + 16, 12), title, fill=(255, 255, 255), font=header_font)
            combined.paste(img_p, (x0, header_h))

        combined.save(diff_out_path, format="PNG")
        diff_image_rel = f"diff_images/{diff_out_path.name}"

    return {
        "compared": True,
        "baseline_size": [bw, bh],
        "target_size": [tw, th],
        "size_diff_px": [dw, dh],
        "max_size_diff_px": max_size_diff,
        "total_pixels": total_pixels,
        "diff_pixels": diff_pixels,
        "diff_ratio_percent": diff_ratio_pct,
        "diff_image_rel": diff_image_rel,
        "verdict": verdict,
        "reasons": reasons,
    }


def compare_svgcheck_pair(
    base_sc: dict[str, Any] | None,
    targ_sc: dict[str, Any] | None,
    sc_cfg: dict[str, Any],
) -> dict[str, Any]:
    if not base_sc or not targ_sc:
        return {
            "compared": False,
            "verdict": "NG",
            "reasons": ["svgcheck 結果が欠損 (SVG 未生成または実行失敗)"],
        }

    allow_count_change = bool(sc_cfg["allow_element_count_change"])
    max_inc_total = int(sc_cfg["max_issue_increase_total"])
    max_inc_kind = {k: int(v) for k, v in sc_cfg.get("max_issue_increase_by_kind", {}).items()}
    shift_warn = float(sc_cfg["bbox_shift_warn_px"])
    shift_fail = float(sc_cfg["bbox_shift_fail_px"])

    verdict = "OK"
    reasons: list[str] = []

    if not base_sc.get("parse_ok") or base_sc.get("exit_code") == 2:
        verdict = worse_verdict(verdict, "NG")
        reasons.append(f"Baseline svgcheck パース異常 (exit={base_sc.get('exit_code')})")
    if not targ_sc.get("parse_ok") or targ_sc.get("exit_code") == 2:
        verdict = worse_verdict(verdict, "NG")
        reasons.append(f"Target svgcheck パース異常 (exit={targ_sc.get('exit_code')})")

    b_counts = base_sc.get("counts") or {}
    t_counts = targ_sc.get("counts") or {}
    count_deltas = {
        key: int(t_counts.get(key, 0)) - int(b_counts.get(key, 0))
        for key in ("nodes", "containers", "edges")
    }
    if not allow_count_change and any(v != 0 for v in count_deltas.values()):
        verdict = worse_verdict(verdict, "NG")
        reasons.append(
            f"要素数変化 (nodes {count_deltas['nodes']:+d}, "
            f"containers {count_deltas['containers']:+d}, edges {count_deltas['edges']:+d})"
        )

    b_total = int(base_sc.get("issue_total", 0))
    t_total = int(targ_sc.get("issue_total", 0))
    delta_total = t_total - b_total
    if delta_total > max_inc_total:
        verdict = worse_verdict(verdict, "NG")
        reasons.append(f"svgcheck issue 総数増加 {b_total} -> {t_total} ({delta_total:+d} > 許容 {max_inc_total})")

    b_kinds = base_sc.get("issue_counts_by_kind") or {}
    t_kinds = targ_sc.get("issue_counts_by_kind") or {}
    kind_deltas: dict[str, int] = {}
    for k in SVGCHECK_KINDS:
        d = int(t_kinds.get(k, 0)) - int(b_kinds.get(k, 0))
        kind_deltas[k] = d
        limit_k = max_inc_kind.get(k, 0)
        if d > limit_k:
            verdict = worse_verdict(verdict, "NG")
            reasons.append(f"svgcheck {k} 増加 {b_kinds.get(k, 0)} -> {t_kinds.get(k, 0)} ({d:+d} > 許容 {limit_k})")

    b_issue_set = {(i["kind"], i["message"]) for i in base_sc.get("issues", [])}
    t_issue_set = {(i["kind"], i["message"]) for i in targ_sc.get("issues", [])}
    added_issues = [{"kind": k, "message": m} for k, m in sorted(t_issue_set - b_issue_set)]
    removed_issues = [{"kind": k, "message": m} for k, m in sorted(b_issue_set - t_issue_set)]

    b_boxes = base_sc.get("boxes") or {}
    t_boxes = targ_sc.get("boxes") or {}
    common_ids = sorted(set(b_boxes) & set(t_boxes))
    missing_ids = sorted(set(b_boxes) - set(t_boxes))
    added_ids = sorted(set(t_boxes) - set(b_boxes))

    max_shift_px = 0.0
    max_shift_id: str | None = None
    top_shifts: list[dict[str, Any]] = []
    for eid in common_ids:
        bb, tb = b_boxes[eid], t_boxes[eid]
        shift = max(
            abs(float(tb["x"]) - float(bb["x"])),
            abs(float(tb["y"]) - float(bb["y"])),
            abs(float(tb["w"]) - float(bb["w"])),
            abs(float(tb["h"]) - float(bb["h"])),
        )
        if shift > 0.0:
            top_shifts.append({"id": eid, "shift_px": round(shift, 2)})
        if shift > max_shift_px:
            max_shift_px = shift
            max_shift_id = eid

    top_shifts.sort(key=lambda x: (-x["shift_px"], x["id"]))
    max_shift_px = round(max_shift_px, 2)

    if max_shift_px > shift_fail:
        verdict = worse_verdict(verdict, "NG")
        reasons.append(f"最大座標ズレ {max_shift_px:.1f}px ({max_shift_id}) > fail しきい値 {shift_fail}px")
    elif max_shift_px > shift_warn:
        verdict = worse_verdict(verdict, "WARN")
        reasons.append(f"最大座標ズレ {max_shift_px:.1f}px ({max_shift_id}) > warn しきい値 {shift_warn}px")

    return {
        "compared": True,
        "baseline_counts": b_counts,
        "target_counts": t_counts,
        "count_deltas": count_deltas,
        "baseline_issue_total": b_total,
        "target_issue_total": t_total,
        "issue_delta_total": delta_total,
        "issue_deltas_by_kind": kind_deltas,
        "added_issues": added_issues,
        "removed_issues": removed_issues,
        "max_bbox_shift_px": max_shift_px,
        "max_bbox_shift_id": max_shift_id,
        "top_bbox_shifts": top_shifts[:10],
        "missing_box_ids": missing_ids,
        "added_box_ids": added_ids,
        "verdict": verdict,
        "reasons": reasons,
    }


def render_markdown(summary: dict[str, Any], include_meta_comment: bool) -> str:
    meta = summary["meta"]
    verdict = summary["verdict"]
    cats = summary["categories"]
    base_ver = meta["baseline"]
    targ_ver = meta["target"]
    kit_ref = meta["kit_ref"]
    kit_sha_short = meta["kit_sha"][:7]
    run_url = summary.get("run_url") or ""

    lines: list[str] = []
    lines.append(f"## d2 バージョン互換検証レポート: {VERDICT_BADGE[verdict]}")
    lines.append("")
    lines.append("| 項目 | 値 |")
    lines.append("|---|---|")
    lines.append(f"| 総合判定 | **{VERDICT_BADGE[verdict]}** |")
    lines.append(f"| 検証対象 d2 | `{targ_ver}` (実検出: `{summary['target_detected_version']}`) |")
    lines.append(f"| 基準 d2 | `{base_ver}` (実検出: `{summary['baseline_detected_version']}`) |")
    lines.append(f"| process-diagram-kit | `{kit_ref}` (`{kit_sha_short}`) |")
    lines.append(f"| トリガー / 実行時刻 (UTC) | `{summary['trigger']}` / `{summary['generated_at_utc']}` |")
    if run_url:
        lines.append(f"| Workflow Run / Artifacts | [実行ログ・比較 HTML / PNG 差分をダウンロード]({run_url}) |")
    lines.append("")

    lines.append("### カテゴリ別サマリ")
    lines.append("")
    lines.append("| カテゴリ | 判定 | サマリ |")
    lines.append("|---|---|---|")
    lines.append(f"| コンパイル (`make check/build/buildpng`) | {VERDICT_BADGE[cats['compile']['verdict']]} | {cats['compile']['summary']} |")
    lines.append(f"| 構造・レイアウト (`scripts/svgcheck.py`) | {VERDICT_BADGE[cats['svgcheck']['verdict']]} | {cats['svgcheck']['summary']} |")
    lines.append(f"| 見た目差分 (PNG ピクセル比較) | {VERDICT_BADGE[cats['png']['verdict']]} | {cats['png']['summary']} |")
    lines.append(f"| 補助スクリプト (`scripts/` 全検証) | {VERDICT_BADGE[cats['scripts']['verdict']]} | {cats['scripts']['summary']} |")
    lines.append("")

    lines.append("### 図ファイル別結果")
    lines.append("")
    lines.append("| 図ファイル | 判定 | コンパイル (SVG/PNG) | PNG 差分率 | サイズ変化 | svgcheck (issues / 要素数 / 最大ズレ) |")
    lines.append("|---|---|---|---|---|---|")
    for rel_d2, f in summary["files"].items():
        comp_str = f"{'✅' if f['target_svg_ok'] else '❌'} / {'✅' if f['target_png_ok'] else '❌'}"
        if not (f["baseline_svg_ok"] and f["baseline_png_ok"]):
            comp_str += " (基準NG)"
        png = f["png"]
        if png.get("compared"):
            png_str = f"{png['diff_ratio_percent']:.3f}%"
            bs, ts = png["baseline_size"], png["target_size"]
            size_str = f"{ts[0]}x{ts[1]}" if bs == ts else f"{bs[0]}x{bs[1]} → {ts[0]}x{ts[1]}"
        else:
            png_str = "-"
            size_str = "-"

        sc = f["svgcheck"]
        if sc.get("compared"):
            cd = sc["count_deltas"]
            cnt_note = "OK" if all(v == 0 for v in cd.values()) else f"N{cd['nodes']:+d}/C{cd['containers']:+d}/E{cd['edges']:+d}"
            sc_str = (
                f"{sc['baseline_issue_total']}→{sc['target_issue_total']} ({sc['issue_delta_total']:+d}) "
                f"/ {cnt_note} / {sc['max_bbox_shift_px']:.1f}px"
            )
        else:
            sc_str = "比較不可"

        lines.append(f"| `{rel_d2}` | {VERDICT_BADGE[f['verdict']]} | {comp_str} | {png_str} | {size_str} | {sc_str} |")
    lines.append("")

    # コンパイルエラー詳細
    compile_errors = [
        (rel_d2, f) for rel_d2, f in summary["files"].items()
        if not (f["target_svg_ok"] and f["target_png_ok"] and f["baseline_svg_ok"] and f["baseline_png_ok"])
    ]
    if compile_errors:
        lines.append("<details>")
        lines.append(f"<summary>コンパイルエラー詳細 ({len(compile_errors)} 件)</summary>")
        lines.append("")
        for rel_d2, f in compile_errors:
            lines.append(f"#### `{rel_d2}`")
            for label, err in (
                (f"Target ({targ_ver}) SVG", f.get("target_svg_error")),
                (f"Target ({targ_ver}) PNG", f.get("target_png_error")),
                (f"Baseline ({base_ver}) SVG", f.get("baseline_svg_error")),
                (f"Baseline ({base_ver}) PNG", f.get("baseline_png_error")),
            ):
                if not err:
                    continue
                msg = short_text((err.get("stderr") or "") + "\n" + (err.get("stdout") or ""), 1000)
                lines.append(f"- **{label}** (exit={err.get('exit_code')}):")
                lines.append("```text")
                lines.append(msg or "(出力なし)")
                lines.append("```")
        lines.append("</details>")
        lines.append("")

    # svgcheck 新規悪化・ズレ詳細
    sc_notable = [
        (rel_d2, f["svgcheck"])
        for rel_d2, f in summary["files"].items()
        if f["svgcheck"].get("compared") and (
            f["svgcheck"]["verdict"] != "OK" or f["svgcheck"]["added_issues"]
        )
    ]
    if sc_notable:
        lines.append("<details>")
        lines.append(f"<summary>svgcheck.py 差分詳細 ({len(sc_notable)} 件)</summary>")
        lines.append("")
        for rel_d2, sc in sc_notable:
            lines.append(f"#### `{rel_d2}` ({VERDICT_BADGE[sc['verdict']]})")
            for r in sc.get("reasons", []):
                lines.append(f"- {r}")
            if sc.get("added_issues"):
                lines.append("- 新規に増加した issue:")
                for item in sc["added_issues"][:15]:
                    lines.append(f"  - `{item['kind']}` {item['message']}")
            if sc.get("top_bbox_shifts"):
                top_str = ", ".join(f"`{s['id']}` ({s['shift_px']}px)" for s in sc["top_bbox_shifts"][:5])
                lines.append(f"- 主な座標ズレ: {top_str}")
        lines.append("</details>")
        lines.append("")

    # scripts/ 検証詳細
    lines.append("<details>")
    lines.append(f"<summary>scripts/ 全スクリプト動作検証 ({cats['scripts']['summary']})</summary>")
    lines.append("")
    for role_label, role_key in ((f"Target ({targ_ver})", "target"), (f"Baseline ({base_ver})", "baseline")):
        sr = summary["scripts"][role_key]
        lines.append(f"#### {role_label}: {sr['passed_checks']}/{sr['total_checks']} passed")
        lines.append("")
        lines.append("| スクリプト | ケース | 結果 | 詳細 |")
        lines.append("|---|---|---|---|")
        for chk in sr["checks"]:
            mark = "✅" if chk["passed"] else "❌"
            detail = chk["detail"].replace("|", "\\|").replace("\n", " ")
            lines.append(f"| `{chk['script']}` | `{chk['case']}` | {mark} | {detail} |")
        lines.append("")
    lines.append("</details>")
    lines.append("")

    # 適用しきい値
    lines.append("<details>")
    lines.append("<summary>適用したしきい値設定 (.github/d2-compat.json)</summary>")
    lines.append("")
    lines.append("```json")
    lines.append(json.dumps(summary["config"], ensure_ascii=False, indent=2))
    lines.append("```")
    lines.append("</details>")
    lines.append("")

    body = "\n".join(lines)
    meta_comment = f"<!-- d2-compat-meta: {json.dumps(meta, ensure_ascii=False, separators=(',', ':'))} -->\n"

    if include_meta_comment:
        budget = MAX_ISSUE_BODY_CHARS - len(meta_comment) - 120
        if len(body) > budget:
            body = body[:budget] + "\n\n... *(出力が上限を超えたため省略しました。全文は Workflow Artifact の `report.html` / `summary.json` を参照してください)*\n"
        return body + "\n" + meta_comment
    return body


def render_issue_comment(summary: dict[str, Any]) -> str:
    meta = summary["meta"]
    cats = summary["categories"]
    run_url = summary.get("run_url") or ""
    lines = [
        f"### 再検証結果: {VERDICT_BADGE[summary['verdict']]}",
        "",
        f"- **process-diagram-kit**: `{meta['kit_ref']}` (`{meta['kit_sha'][:7]}`)",
        f"- **比較対象**: `d2 {meta['baseline']}` vs `d2 {meta['target']}`",
        f"- **トリガー / 時刻 (UTC)**: `{summary['trigger']}` / `{summary['generated_at_utc']}`",
        f"- **コンパイル**: {VERDICT_BADGE[cats['compile']['verdict']]} — {cats['compile']['summary']}",
        f"- **svgcheck.py**: {VERDICT_BADGE[cats['svgcheck']['verdict']]} — {cats['svgcheck']['summary']}",
        f"- **PNG 差分**: {VERDICT_BADGE[cats['png']['verdict']]} — {cats['png']['summary']}",
        f"- **scripts/ 検証**: {VERDICT_BADGE[cats['scripts']['verdict']]} — {cats['scripts']['summary']}",
    ]
    if run_url:
        lines.append(f"- **Workflow Run / Artifacts**: {run_url}")
    return "\n".join(lines) + "\n"


def render_html_report(summary: dict[str, Any]) -> str:
    meta = summary["meta"]
    verdict = summary["verdict"]
    color_map = {"OK": "#15803d", "WARN": "#b45309", "NG": "#b91c1c"}
    bg_map = {"OK": "#dcfce7", "WARN": "#fef3c7", "NG": "#fee2e2"}

    def esc(v: Any) -> str:
        return html.escape(str(v))

    rows_html: list[str] = []
    gallery_html: list[str] = []
    for rel_d2, f in summary["files"].items():
        png = f["png"]
        sc = f["svgcheck"]
        v = f["verdict"]
        png_str = f"{png['diff_ratio_percent']:.4f}%" if png.get("compared") else "-"
        size_str = (
            f"{png['baseline_size'][0]}x{png['baseline_size'][1]} -> {png['target_size'][0]}x{png['target_size'][1]}"
            if png.get("compared")
            else "-"
        )
        sc_str = (
            f"issues {sc['baseline_issue_total']}→{sc['target_issue_total']} ({sc['issue_delta_total']:+d}), "
            f"max shift {sc['max_bbox_shift_px']:.1f}px"
            if sc.get("compared")
            else "比較不可"
        )
        reasons_str = "<br>".join(esc(r) for r in f.get("reasons", [])) or "-"
        rows_html.append(
            f"<tr>"
            f"<td><code>{esc(rel_d2)}</code></td>"
            f"<td style='font-weight:bold;color:{color_map[v]};background:{bg_map[v]}'>{esc(VERDICT_BADGE[v])}</td>"
            f"<td>{'OK' if f['target_svg_ok'] else 'NG'} / {'OK' if f['target_png_ok'] else 'NG'}</td>"
            f"<td>{esc(png_str)}</td>"
            f"<td>{esc(size_str)}</td>"
            f"<td>{esc(sc_str)}</td>"
            f"<td>{reasons_str}</td>"
            f"</tr>"
        )
        if png.get("diff_image_rel"):
            rel_img = png["diff_image_rel"]
            gallery_html.append(
                f"<div class='card'>"
                f"<h3><code>{esc(rel_d2)}</code> — {esc(VERDICT_BADGE[v])} (PNG diff: {png['diff_ratio_percent']:.4f}%)</h3>"
                f"<p>{reasons_str}</p>"
                f"<a href='{esc(rel_img)}' target='_blank'><img src='{esc(rel_img)}' alt='{esc(rel_d2)}'></a>"
                f"</div>"
            )

    scripts_rows: list[str] = []
    for role_label, role_key in ((f"Target ({meta['target']})", "target"), (f"Baseline ({meta['baseline']})", "baseline")):
        for chk in summary["scripts"][role_key]["checks"]:
            c_col = "#15803d" if chk["passed"] else "#b91c1c"
            scripts_rows.append(
                f"<tr>"
                f"<td>{esc(role_label)}</td>"
                f"<td><code>{esc(chk['script'])}</code></td>"
                f"<td><code>{esc(chk['case'])}</code></td>"
                f"<td style='color:{c_col};font-weight:bold'>{'PASS' if chk['passed'] else 'FAIL'}</td>"
                f"<td>{esc(chk['detail'])}</td>"
                f"</tr>"
            )

    return f"""<!DOCTYPE html>
<html lang="ja">
<head>
<meta charset="utf-8">
<title>d2 互換検証レポート ({esc(meta['baseline'])} vs {esc(meta['target'])})</title>
<style>
  body {{ font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; margin: 24px; color: #1f2937; }}
  .banner {{ padding: 16px 20px; border-radius: 8px; background: {bg_map[verdict]}; color: {color_map[verdict]}; border: 1px solid {color_map[verdict]}; }}
  table {{ border-collapse: collapse; width: 100%; margin: 16px 0; font-size: 14px; }}
  th, td {{ border: 1px solid #d1d5db; padding: 8px 10px; text-align: left; vertical-align: top; }}
  th {{ background: #f3f4f6; }}
  code {{ background: #f3f4f6; padding: 1px 4px; border-radius: 3px; }}
  .card {{ border: 1px solid #d1d5db; border-radius: 8px; padding: 16px; margin: 16px 0; background: #fff; }}
  .card img {{ max-width: 100%; height: auto; border: 1px solid #e5e7eb; }}
  pre {{ background: #f9fafb; border: 1px solid #e5e7eb; padding: 12px; overflow-x: auto; font-size: 12px; }}
</style>
</head>
<body>
<div class="banner">
  <h1 style="margin:0 0 8px 0">d2 バージョン互換検証レポート: {esc(VERDICT_BADGE[verdict])}</h1>
  <div>kit: <code>{esc(meta['kit_ref'])}</code> (<code>{esc(meta['kit_sha'][:7])}</code>) / Baseline: <code>{esc(meta['baseline'])}</code> / Target: <code>{esc(meta['target'])}</code> / Trigger: <code>{esc(summary['trigger'])}</code> / {esc(summary['generated_at_utc'])}</div>
</div>

<h2>図ファイル別比較結果</h2>
<table>
  <thead>
    <tr><th>図ファイル</th><th>判定</th><th>Target SVG/PNG</th><th>PNG 差分率</th><th>サイズ</th><th>svgcheck 差分</th><th>理由</th></tr>
  </thead>
  <tbody>
    {"".join(rows_html)}
  </tbody>
</table>

<h2>PNG 比較画像ギャラリー (Before / After / Diff)</h2>
{"".join(gallery_html) if gallery_html else "<p>差分画像は生成されませんでした (全図一致またはコンパイル失敗)。</p>"}

<h2>scripts/ 全スクリプト動作検証</h2>
<table>
  <thead>
    <tr><th>対象</th><th>スクリプト</th><th>ケース</th><th>結果</th><th>詳細</th></tr>
  </thead>
  <tbody>
    {"".join(scripts_rows)}
  </tbody>
</table>

<h2>適用設定 (.github/d2-compat.json)</h2>
<pre>{esc(json.dumps(summary['config'], ensure_ascii=False, indent=2))}</pre>
</body>
</html>
"""


def main() -> int:
    parser = argparse.ArgumentParser(description="baseline と target の d2 検証結果を比較しレポートを生成する")
    parser.add_argument("--config", required=True, type=Path)
    parser.add_argument("--baseline-dir", required=True, type=Path)
    parser.add_argument("--target-dir", required=True, type=Path)
    parser.add_argument("--out-dir", required=True, type=Path)
    parser.add_argument("--kit-ref", required=True)
    parser.add_argument("--kit-sha", required=True)
    parser.add_argument("--trigger", default="workflow_dispatch")
    parser.add_argument("--run-url", default="")
    args = parser.parse_args()

    config = load_json(args.config)
    base_suite = load_json(args.baseline_dir / "suite_result.json")
    targ_suite = load_json(args.target_dir / "suite_result.json")
    base_scripts = load_json(args.baseline_dir / "scripts_result.json")
    targ_scripts = load_json(args.target_dir / "scripts_result.json")

    out_dir = args.out_dir.resolve()
    out_dir.mkdir(parents=True, exist_ok=True)
    diff_img_dir = out_dir / "diff_images"

    base_ver = base_suite["requested_d2_version"]
    targ_ver = targ_suite["requested_d2_version"]

    all_files = sorted(set(base_suite["files"]) | set(targ_suite["files"]))
    files_report: dict[str, Any] = {}

    compile_verdict = "OK"
    svgcheck_verdict = "OK"
    png_verdict = "OK"

    if (
        base_suite["commands"]["make_check"]["exit_code"] != 0
        or base_suite["commands"]["make_build"]["exit_code"] != 0
        or base_suite["commands"]["make_buildpng"]["exit_code"] != 0
        or targ_suite["commands"]["make_check"]["exit_code"] != 0
        or targ_suite["commands"]["make_build"]["exit_code"] != 0
        or targ_suite["commands"]["make_buildpng"]["exit_code"] != 0
    ):
        compile_verdict = "NG"

    png_diff_files = 0
    max_png_diff_pct = 0.0
    max_bbox_shift_overall = 0.0

    for rel_d2 in all_files:
        bf = base_suite["files"].get(rel_d2, {})
        tf = targ_suite["files"].get(rel_d2, {})
        b_svg_ok = bool(bf.get("svg_ok"))
        b_png_ok = bool(bf.get("png_ok"))
        t_svg_ok = bool(tf.get("svg_ok"))
        t_png_ok = bool(tf.get("png_ok"))

        file_verdict = "OK"
        file_reasons: list[str] = []

        if not (b_svg_ok and b_png_ok):
            file_verdict = worse_verdict(file_verdict, "NG")
            compile_verdict = worse_verdict(compile_verdict, "NG")
            file_reasons.append(f"Baseline ({base_ver}) ビルド失敗 (SVG={b_svg_ok}, PNG={b_png_ok})")
        if not (t_svg_ok and t_png_ok):
            file_verdict = worse_verdict(file_verdict, "NG")
            compile_verdict = worse_verdict(compile_verdict, "NG")
            file_reasons.append(f"Target ({targ_ver}) ビルド失敗 (SVG={t_svg_ok}, PNG={t_png_ok})")

        if b_svg_ok and t_svg_ok:
            sc_cmp = compare_svgcheck_pair(bf.get("svgcheck"), tf.get("svgcheck"), config["svgcheck"])
            svgcheck_verdict = worse_verdict(svgcheck_verdict, sc_cmp["verdict"])
            file_verdict = worse_verdict(file_verdict, sc_cmp["verdict"])
            file_reasons.extend(sc_cmp.get("reasons", []))
            if sc_cmp.get("compared"):
                max_bbox_shift_overall = max(max_bbox_shift_overall, float(sc_cmp["max_bbox_shift_px"]))
        else:
            sc_cmp = {"compared": False, "verdict": "NG", "reasons": ["SVG 未生成のため svgcheck 比較不可"]}
            svgcheck_verdict = worse_verdict(svgcheck_verdict, "NG")

        if b_png_ok and t_png_ok:
            b_png_path = args.baseline_dir / "artifacts" / "out" / bf["png_rel"]
            t_png_path = args.target_dir / "artifacts" / "out" / tf["png_rel"]
            diff_out = diff_img_dir / f"{safe_filename(rel_d2)}.png"
            png_cmp = compare_png_pair(b_png_path, t_png_path, config["png"], diff_out, base_ver, targ_ver)
            png_verdict = worse_verdict(png_verdict, png_cmp["verdict"])
            file_verdict = worse_verdict(file_verdict, png_cmp["verdict"])
            file_reasons.extend(png_cmp.get("reasons", []))
            if png_cmp["diff_ratio_percent"] > 0.0 or png_cmp["max_size_diff_px"] > 0:
                png_diff_files += 1
            max_png_diff_pct = max(max_png_diff_pct, float(png_cmp["diff_ratio_percent"]))
        else:
            png_cmp = {"compared": False, "verdict": "NG", "reasons": ["PNG 未生成のため画像比較不可"]}
            png_verdict = worse_verdict(png_verdict, "NG")

        files_report[rel_d2] = {
            "verdict": file_verdict,
            "reasons": file_reasons,
            "baseline_svg_ok": b_svg_ok,
            "baseline_png_ok": b_png_ok,
            "target_svg_ok": t_svg_ok,
            "target_png_ok": t_png_ok,
            "baseline_svg_error": bf.get("svg_error"),
            "baseline_png_error": bf.get("png_error"),
            "target_svg_error": tf.get("svg_error"),
            "target_png_error": tf.get("png_error"),
            "svgcheck": sc_cmp,
            "png": png_cmp,
        }

    scripts_verdict = "OK" if (base_scripts["all_passed"] and targ_scripts["all_passed"]) else "NG"

    overall_verdict = "OK"
    for v in (compile_verdict, svgcheck_verdict, png_verdict, scripts_verdict):
        overall_verdict = worse_verdict(overall_verdict, v)

    fail_on_warn = bool(config.get("verdict", {}).get("fail_on_warn", False))
    should_fail = overall_verdict == "NG" or (overall_verdict == "WARN" and fail_on_warn)

    meta = {
        "kit_ref": args.kit_ref,
        "kit_sha": args.kit_sha,
        "baseline": base_ver,
        "target": targ_ver,
        "verdict": overall_verdict,
    }

    base_labels = list(config.get("issue", {}).get("base_labels", ["d2-compat"]))
    verdict_label = f"d2-compat:{overall_verdict.lower()}"
    issue_title = f"[d2-compat] d2 {targ_ver} 検証結果: {overall_verdict} (kit: {args.kit_ref} / 基準: {base_ver})"

    summary = {
        "generated_at_utc": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "trigger": args.trigger,
        "run_url": args.run_url,
        "verdict": overall_verdict,
        "should_fail_workflow": should_fail,
        "issue_title": issue_title,
        "base_labels": base_labels,
        "verdict_label": verdict_label,
        "baseline_detected_version": base_suite["detected_d2_version"],
        "target_detected_version": targ_suite["detected_d2_version"],
        "meta": meta,
        "categories": {
            "compile": {
                "verdict": compile_verdict,
                "summary": (
                    f"Target SVG {targ_suite['svg_ok_count']}/{targ_suite['diagram_count']}, "
                    f"PNG {targ_suite['png_ok_count']}/{targ_suite['diagram_count']}, "
                    f"make check={targ_suite['commands']['make_check']['exit_code']}"
                ),
            },
            "svgcheck": {
                "verdict": svgcheck_verdict,
                "summary": (
                    f"比較済み {sum(1 for f in files_report.values() if f['svgcheck'].get('compared'))}/{len(all_files)}, "
                    f"最大座標ズレ {max_bbox_shift_overall:.1f}px"
                ),
            },
            "png": {
                "verdict": png_verdict,
                "summary": (
                    f"差分あり {png_diff_files}/{len(all_files)} 図, "
                    f"最大差分率 {max_png_diff_pct:.4f}% (tol={config['png']['channel_tolerance']})"
                ),
            },
            "scripts": {
                "verdict": scripts_verdict,
                "summary": (
                    f"Target {targ_scripts['passed_checks']}/{targ_scripts['total_checks']} passed, "
                    f"Baseline {base_scripts['passed_checks']}/{base_scripts['total_checks']} passed"
                ),
            },
        },
        "files": files_report,
        "scripts": {
            "baseline": base_scripts,
            "target": targ_scripts,
        },
        "config": config,
    }

    (out_dir / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (out_dir / "step_summary.md").write_text(render_markdown(summary, include_meta_comment=False) + "\n", encoding="utf-8")
    (out_dir / "issue_body.md").write_text(render_markdown(summary, include_meta_comment=True), encoding="utf-8")
    (out_dir / "issue_comment.md").write_text(render_issue_comment(summary), encoding="utf-8")
    (out_dir / "report.html").write_text(render_html_report(summary), encoding="utf-8")

    print(
        f"[compare_d2_results] verdict={overall_verdict} (should_fail={should_fail}) "
        f"compile={compile_verdict} svgcheck={svgcheck_verdict} png={png_verdict} scripts={scripts_verdict}"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
