#!/usr/bin/env python3
"""Layout detection parameter probe for PaddleOCR-VL.

Loads model once, runs a parameter grid over LayoutDetection configs on a PDF page,
reports coverage / gap statistics, and draws overlay images.

Usage:
    python tools/layout_probe.py <pdf_path> --page 1 --outdir <dir>
"""

import argparse
import json
import os
import sys
import time
from collections import OrderedDict
from dataclasses import dataclass, field

import numpy as np
from PIL import Image, ImageDraw, ImageFont
import pypdfium2 as pdfium
from paddleocr import LayoutDetection

# ── Target zones (normalized y_frac) ──
TARGET_ZONES = OrderedDict(
    [
        ("mid_gap", (0.348, 0.454)),
        ("bottom_gap", (0.887, 1.0)),
    ]
)

# Labels the production pipeline drops (server.py markdown_ignore_labels).
# A target zone "touched" only by these labels is NOT recovered content-wise.
IGNORE_LABELS = {"number", "footnote", "header", "footer", "aside_text"}

# Label → color for overlay
LABEL_COLORS = {
    "text": (0, 120, 255),
    "title": (255, 80, 0),
    "figure": (0, 180, 100),
    "table": (150, 50, 200),
    "header": (200, 200, 0),
    "footer": (200, 100, 0),
    "reference": (100, 100, 100),
    "paragraph_title": (255, 0, 100),
    "equation": (0, 200, 200),
    "caption": (100, 180, 0),
    "figure_caption": (100, 180, 0),
    "table_caption": (100, 180, 0),
    "document_title": (200, 50, 0),
    "section_header": (255, 120, 0),
    "page_number": (180, 180, 0),
    "number": (180, 180, 0),
    "footnote": (160, 100, 60),
    "aside_text": (140, 140, 140),
    "unknown": (128, 128, 128),
}

OVERLAY_ALPHA = 80


# ── Config grid ──
def build_configs():
    """Return list of (name, layout_kwargs, render_scale)."""
    cfgs = []

    def add(name, layout_kwargs, scale=2.0):
        cfgs.append((name, layout_kwargs, scale))

    # 1. Baseline (all defaults) — reproduces documented bottom-zone miss
    add("baseline", {})

    # 2. Resolution axis
    add("scale_1_0", {}, scale=1.0)
    add("scale_2_8", {}, scale=2.8)

    # 3. Threshold axis
    add("thresh_0_3", {"threshold": 0.3})
    add("thresh_0_2", {"threshold": 0.2})
    add(
        "thresh_dict",
        {"threshold": {"text": 0.2, "paragraph_title": 0.3, "default": 0.3}},
    )

    # 4. Post-processing axes (single-axis)
    add("nms_true", {"layout_nms": True})
    add("unclip_105", {"layout_unclip_ratio": 1.05})
    add("merge_large", {"layout_merge_bboxes_mode": "large"})
    add("merge_union", {"layout_merge_bboxes_mode": "union"})

    # 5. Combinations around the winning threshold=0.2 axis.
    #    These disambiguate whether NMS / unclip help or hurt content recovery.
    add("thresh_0_2_unclip", {"threshold": 0.2, "layout_unclip_ratio": 1.05})
    add("thresh_0_2_nms", {"threshold": 0.2, "layout_nms": True})
    add(
        "thresh_0_2_nms_unclip",
        {"threshold": 0.2, "layout_nms": True, "layout_unclip_ratio": 1.05},
    )

    # 6. img_size: documented as UNSUPPORTED by PP-DocLayout_plus-L (raises).
    #    Kept so the report can state this finding factually.
    add("img_size_1920", {"img_size": 1920})

    return cfgs


@dataclass
class ConfigResult:
    name: str
    n_boxes: int
    boxes: list = field(repr=False)
    area_coverage: float  # union area / total area
    page_height: int
    page_width: int
    vertical_gaps: list  # [(y0_frac, y1_frac, gap_px), ...]
    target_covered: dict  # zone_name -> bool (ANY box, incl. ignore-labels)
    target_covered_content: (
        dict  # zone_name -> bool (CONTENT boxes only) = true pass/fail
    )
    confidences: list = field(repr=False)
    elapsed_ms: float = 0.0


def parse_boxes(det_result):
    """Extract box list from LayoutDetection predict() output."""
    boxes = []
    if not det_result or len(det_result) == 0:
        return boxes
    for item in det_result:
        for b in item.get("boxes", []):
            label = b.get("label", "unknown")
            score = b.get("score", 0.0)
            coord = b.get("coordinate", [0, 0, 0, 0])
            boxes.append({"label": label, "score": score, "coordinate": list(coord)})
    return boxes


def compute_vertical_gaps(boxes, page_w, page_h, main_x_margin=0.15):
    """Find vertical gaps > 30px in the main text column.

    main_x_margin: fraction of page width to exclude from left/right edges.
    """
    x_min = page_w * main_x_margin
    x_max = page_w * (1 - main_x_margin)

    # Collect y-intervals of boxes overlapping the main column
    intervals = []
    for b in boxes:
        x1, y1, x2, y2 = b["coordinate"]
        if x1 < x_max and x2 > x_min:
            intervals.append((min(y1, y2), max(y1, y2)))

    if not intervals:
        return [(0.0, 1.0, page_h)]

    # Sort and merge
    intervals.sort(key=lambda p: p[0])
    merged = []
    for y0, y1 in intervals:
        if merged and y0 <= merged[-1][1]:
            merged[-1] = (merged[-1][0], max(merged[-1][1], y1))
        else:
            merged.append((y0, y1))

    # Find gaps > 30px
    gaps = []
    prev = 0
    for y0, y1 in merged:
        gap = y0 - prev
        if gap > 30:
            gaps.append((prev / page_h, y0 / page_h, gap))
        prev = max(prev, y1)
    # trailing gap
    trailing = page_h - prev
    if trailing > 30:
        gaps.append((prev / page_h, 1.0, trailing))

    return gaps


def _covered_zones(boxes, page_h, page_w, main_x_margin):
    """Return {zone_name: bool} for the given box subset via merged y-intervals."""
    x_min = page_w * main_x_margin
    x_max = page_w * (1 - main_x_margin)

    intervals = []
    for b in boxes:
        x1, y1, x2, y2 = b["coordinate"]
        if x1 < x_max and x2 > x_min:
            intervals.append((min(y1, y2), max(y1, y2)))

    intervals.sort(key=lambda p: p[0])
    merged = []
    for y0, y1 in intervals:
        if merged and y0 <= merged[-1][1]:
            merged[-1] = (merged[-1][0], max(merged[-1][1], y1))
        else:
            merged.append((y0, y1))

    covered = {}
    for zone_name, (z0, z1) in TARGET_ZONES.items():
        z0_px = z0 * page_h
        z1_px = z1 * page_h
        ok = False
        for my0, my1 in merged:
            if my0 < z1_px and my1 > z0_px:
                ok = True
                break
        covered[zone_name] = ok
    return covered


def check_target_covered(boxes, page_h, page_w, main_x_margin=0.15):
    """Check target-zone coverage two ways.

    Returns (any_box, content_only):
      - any_box: covered by ANY box (incl. ignore-labels like footer/header).
      - content_only: covered by a CONTENT box only (excludes IGNORE_LABELS),
        which is what the production pipeline actually keeps in the markdown.
        This is the true pass/fail criterion.
    """
    any_box = _covered_zones(boxes, page_h, page_w, main_x_margin)
    content_boxes = [b for b in boxes if b["label"] not in IGNORE_LABELS]
    content_only = _covered_zones(content_boxes, page_h, page_w, main_x_margin)
    return any_box, content_only


def compute_area_coverage(boxes, page_w, page_h):
    """Fraction of page area covered by at least one box."""
    if not boxes:
        return 0.0
    total = page_w * page_h
    if total <= 0:
        return 0.0
    # Use a pixel mask for accurate union area
    mask = np.zeros((page_h, page_w), dtype=bool)
    for b in boxes:
        x1, y1, x2, y2 = b["coordinate"]
        x1 = max(0, int(round(x1)))
        y1 = max(0, int(round(y1)))
        x2 = min(page_w, int(round(x2)))
        y2 = min(page_h, int(round(y2)))
        if x1 < x2 and y1 < y2:
            mask[y1:y2, x1:x2] = True
    return float(mask.sum()) / float(total)


def run_single_config(det, pil_img, page_w, page_h, config_name, config_kwargs):
    """Create a LayoutDetection with config_kwargs, run prediction, return ConfigResult.

    det is a 'warm-up' instance; we use its class to create new instances.
    """
    t0 = time.time()
    # Create a new instance with this config's parameters
    runner = type(det)(**config_kwargs)
    img_arr = np.array(pil_img.convert("RGB"))
    raw = runner.predict(img_arr)
    runner.close()
    boxes = parse_boxes(raw)
    elapsed = (time.time() - t0) * 1000

    any_cov, content_cov = check_target_covered(boxes, page_h, page_w)
    result = ConfigResult(
        name=config_name,
        n_boxes=len(boxes),
        boxes=boxes,
        area_coverage=compute_area_coverage(boxes, page_w, page_h),
        page_height=page_h,
        page_width=page_w,
        vertical_gaps=compute_vertical_gaps(boxes, page_w, page_h),
        target_covered=any_cov,
        target_covered_content=content_cov,
        confidences=[b["score"] for b in boxes],
        elapsed_ms=round(elapsed, 1),
    )
    return result


def draw_overlay(pil_img, result, out_path):
    """Draw boxes + target zones onto the page image."""
    img = pil_img.convert("RGBA")
    overlay = Image.new("RGBA", img.size, (0, 0, 0, 0))
    draw = ImageDraw.Draw(overlay)
    w, h = img.size

    # Draw boxes
    for b in result.boxes:
        x1, y1, x2, y2 = b["coordinate"]
        label = b["label"]
        score = b["score"]
        color = LABEL_COLORS.get(label, (128, 128, 128))
        # Fill
        draw.rectangle([x1, y1, x2, y2], fill=(*color, OVERLAY_ALPHA))
        # Outline
        draw.rectangle([x1, y1, x2, y2], outline=color, width=2)
        # Label
        text = f"{label} {score:.2f}"
        draw.text((x1 + 2, y1 + 2), text, fill=(255, 255, 255, 230))

    # Draw target zones as hatched overlays
    for zone_name, (z0, z1) in TARGET_ZONES.items():
        y0_px = int(z0 * h)
        y1_px = int(z1 * h)
        # semi-transparent red overlay
        draw.rectangle([0, y0_px, w, y1_px], fill=(255, 0, 0, 40))
        # label
        draw.text(
            (w // 2 - 60, y0_px + 4), f"<< {zone_name} >>", fill=(255, 60, 60, 220)
        )

    # Draw unmerged gap regions in blue
    for gap_z0, gap_z1, _ in result.vertical_gaps:
        gy0 = int(gap_z0 * h)
        gy1 = int(gap_z1 * h)
        draw.rectangle([0, gy0, w, gy1], fill=(0, 100, 255, 30))

    img = Image.alpha_composite(img, overlay)
    img = img.convert("RGB")
    img.save(out_path, "PNG")


def print_table(results, pdf_name):
    """Print a markdown table of results."""
    # Content columns are the true pass/fail (exclude ignore-labels).
    # (any) columns show ANY-box overlap incl. footer/header for contrast.
    headers = [
        "Config",
        "Boxes",
        "Coverage",
        "Mid(content)",
        "Bot(content)",
        "Mid(any)",
        "Bot(any)",
        "Elapsed",
    ]
    col_w = [20, 6, 9, 12, 12, 8, 8, 8]
    sep = " | ".join(h.ljust(w) for h, w in zip(headers, col_w))
    print(f"\n## Results: {pdf_name}")
    print(sep)
    print("-|-".join("-" * w for w in col_w))
    for r in results:
        mid_c = "Y" if r.target_covered_content.get("mid_gap", False) else "N"
        bot_c = "Y" if r.target_covered_content.get("bottom_gap", False) else "N"
        mid_a = "Y" if r.target_covered.get("mid_gap", False) else "N"
        bot_a = "Y" if r.target_covered.get("bottom_gap", False) else "N"
        cov = f"{r.area_coverage:.1%}"
        row = [
            r.name.ljust(col_w[0]),
            str(r.n_boxes).rjust(col_w[1]),
            cov.rjust(col_w[2]),
            mid_c.rjust(col_w[3]),
            bot_c.rjust(col_w[4]),
            mid_a.rjust(col_w[5]),
            bot_a.rjust(col_w[6]),
            f"{r.elapsed_ms:.0f}ms".rjust(col_w[7]),
        ]
        print(" | ".join(row))
    print()


def run_probe(pdf_path, page_index, outdir, configs):
    """Run the full probe on one PDF."""
    os.makedirs(outdir, exist_ok=True)
    pdf_name = os.path.splitext(os.path.basename(pdf_path))[0]

    # Open PDF
    doc = pdfium.PdfDocument(pdf_path)
    page = doc[page_index]
    pw_pt, ph_pt = page.get_size()

    # Warm-up: create a LayoutDetection instance (loads model once)
    print(f"[probe] Loading model (warm-up)...")
    t0 = time.time()
    warmup_det = LayoutDetection()
    print(f"[probe] Model loaded in {time.time() - t0:.1f}s")

    results = []
    overlay_dir = os.path.join(outdir, "overlays")
    os.makedirs(overlay_dir, exist_ok=True)

    for config_name, config_kwargs, scale in configs:
        # Render page at this scale
        bitmap = page.render(scale=scale)
        pil_img = bitmap.to_pil()
        pw, ph = pil_img.size
        print(f"  [{config_name}] scale={scale} -> {pw}x{ph}")

        try:
            result = run_single_config(
                warmup_det, pil_img, pw, ph, config_name, config_kwargs
            )
        except Exception as e:
            print(f"  [!] {config_name} FAILED: {e}")
            continue

        results.append(result)
        print(
            f"       boxes={result.n_boxes}  coverage={result.area_coverage:.1%}  "
            f"mid(content)={result.target_covered_content['mid_gap']}  "
            f"bot(content)={result.target_covered_content['bottom_gap']}  "
            f"{result.elapsed_ms:.0f}ms"
        )

        # Overlay
        overlay_path = os.path.join(overlay_dir, f"overlay_{config_name}.png")
        draw_overlay(pil_img, result, overlay_path)
        print(f"       overlay -> {overlay_path}")

    doc.close()
    warmup_det.close()

    # Print results table
    print_table(results, pdf_name)

    return results


def main():
    parser = argparse.ArgumentParser(
        description="Layout detection parameter probe for PaddleOCR-VL"
    )
    parser.add_argument("pdf_path", help="Path to PDF file")
    parser.add_argument(
        "--page", type=int, default=0, help="Page index (0-based, default=0)"
    )
    parser.add_argument(
        "--outdir",
        default=None,
        help="Output directory (default: .run/data/layout-probe/<pdf_name>)",
    )
    parser.add_argument("--json", action="store_true", help="Also dump JSON results")
    args = parser.parse_args()

    pdf_path = os.path.abspath(args.pdf_path)
    if not os.path.exists(pdf_path):
        print(f"ERROR: {pdf_path} not found", file=sys.stderr)
        sys.exit(1)

    pdf_name = os.path.splitext(os.path.basename(pdf_path))[0]
    if args.outdir:
        outdir = os.path.abspath(args.outdir)
    else:
        base = "/Users/yyy/Work/ws/ihs_agtjava/.run/data/layout-probe"
        outdir = os.path.join(base, pdf_name)

    configs = build_configs()
    print(f"[probe] PDF: {pdf_path}  page={args.page}  outdir={outdir}")
    print(f"[probe] Configs: {len(configs)}")

    results = run_probe(pdf_path, args.page, outdir, configs)

    # Dump JSON
    if args.json:
        json_path = os.path.join(outdir, "results.json")
        data = []
        for r in results:
            data.append(
                {
                    "name": r.name,
                    "n_boxes": r.n_boxes,
                    "area_coverage": round(r.area_coverage, 4),
                    "page_size": [r.page_width, r.page_height],
                    "vertical_gaps": [
                        {"y0": round(g0, 4), "y1": round(g1, 4), "px": int(gp)}
                        for g0, g1, gp in r.vertical_gaps
                    ],
                    "target_covered": r.target_covered,
                    "target_covered_content": r.target_covered_content,
                    "confidences": [round(c, 3) for c in r.confidences],
                    "elapsed_ms": r.elapsed_ms,
                }
            )

        class Float32Encoder(json.JSONEncoder):
            def default(self, o):
                if isinstance(o, (np.floating, np.integer)):
                    return o.item()
                return super().default(o)

        with open(json_path, "w") as f:
            json.dump(data, f, indent=2, cls=Float32Encoder)
        print(f"[probe] JSON -> {json_path}")

    print(f"[probe] Done. Overlays in {os.path.join(outdir, 'overlays')}/")


if __name__ == "__main__":
    main()
