#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///

# How to run:
#   uv run agentrt-rag/scripts/gen_whitebox_report.py
#   uv run agentrt-rag/scripts/gen_whitebox_report.py --run-dir .run/data/rag-parse --parser paddleocr-vl

from __future__ import annotations

import argparse
import html
import json
import re
from dataclasses import dataclass
from pathlib import Path
from typing import Final

ROOT: Final = Path(__file__).resolve().parents[2]
RAG_ROOT: Final = ROOT / "agentrt-rag"
LOW_SCORE: Final = 0.70
SUSPICIOUS_LABELS: Final = {
    "unknown",
    "noise",
    "abandon",
    "header",
    "footer",
    "number",
    "page_number",
}


@dataclass(frozen=True, slots=True)
class ReportPaths:
    run_dir: Path
    golden_dir: Path
    score_dir: Path
    out_dir: Path
    parser: str


@dataclass(frozen=True, slots=True)
class DocReport:
    doc_id: str
    category: str
    gate: str
    anchor_hit_rate: float | None
    reading_order_ned: float | None
    table_teds: float | None
    dropped_region_count: int | None
    silent_loss: bool
    html_file: str


def main() -> None:
    paths = parse_args()
    paths.out_dir.mkdir(parents=True, exist_ok=True)
    docs = []
    for score_file in sorted(paths.score_dir.glob("*.json")):
        if score_file.name == "summary.json":
            continue
        score = read_json(score_file)
        doc_id = str(score.get("docId") or score_file.stem)
        golden = read_json(paths.golden_dir / f"{doc_id}.json")
        doc = render_doc(paths, doc_id, golden, score)
        docs.append(doc)
    docs.sort(
        key=lambda d: (
            0 if d.silent_loss else 1,
            0 if d.gate == "FAIL" else 1,
            d.doc_id,
        )
    )
    (paths.out_dir / "index.html").write_text(index_html(paths, docs), encoding="utf-8")
    print(f"wrote {len(docs)} docs to {paths.out_dir}")


def parse_args() -> ReportPaths:
    parser = argparse.ArgumentParser(
        description="Generate static white-box parse acceptance HTML."
    )
    parser.add_argument("--run-dir", default=str(ROOT / ".run/data/rag-parse"))
    parser.add_argument("--golden-dir", default=str(RAG_ROOT / "golden/omnidocbench"))
    parser.add_argument(
        "--score-dir", default=str(RAG_ROOT / "target/parse-golden-report/paddleocr-vl")
    )
    parser.add_argument("--parser", default="")
    parser.add_argument("--output-dir", default="")
    args = parser.parse_args()
    score_dir = Path(args.score_dir).expanduser().resolve()
    parser_name = args.parser or score_dir.name
    out_dir = (
        Path(args.output_dir).expanduser().resolve()
        if args.output_dir
        else score_dir / "_whitebox"
    )
    return ReportPaths(
        run_dir=resolve_run_dir(Path(args.run_dir).expanduser().resolve()),
        golden_dir=Path(args.golden_dir).expanduser().resolve(),
        score_dir=score_dir,
        out_dir=out_dir,
        parser=parser_name,
    )


def resolve_run_dir(base: Path) -> Path:
    latest = base / "latest"
    if latest.exists() and has_doc_artifacts(latest.resolve()):
        return latest.resolve()
    if has_doc_artifacts(base):
        return base
    runs = (
        [p for p in base.iterdir() if p.is_dir() and has_doc_artifacts(p)]
        if base.exists()
        else []
    )
    return max(runs, key=lambda p: p.stat().st_mtime) if runs else base


def has_doc_artifacts(path: Path) -> bool:
    return path.exists() and any(
        p.is_dir()
        and (
            (p / "ledger.json").exists()
            or any(
                page.is_dir() and (page / "res.json").exists()
                for page in p.glob("page_*")
            )
        )
        for p in path.iterdir()
    )


def render_doc(paths: ReportPaths, doc_id: str, golden: dict, score: dict) -> DocReport:
    doc_dir = paths.run_dir / doc_id
    ledger = read_json(doc_dir / "ledger.json")
    pages = sorted([p for p in doc_dir.glob("page_*") if p.is_dir()], key=page_sort)
    page_sections = "".join(
        render_page(paths, doc_dir, page) for page in pages
    ) or missing("MISSING_PAGE_DIRS")
    extracted = "\n".join(read_text(p / "page.md") for p in pages)
    anchors = render_anchors(golden, extracted)
    reading = render_reading_order(golden, score, pages)
    ledger_html, silent_loss = render_ledger(ledger)
    category = str(score.get("category") or golden.get("docType") or "unknown")
    doc = DocReport(
        doc_id=doc_id,
        category=category,
        gate=str(score.get("gateStatus") or score.get("gate") or "UNKNOWN"),
        anchor_hit_rate=metric(score, "anchor_hit_rate", "anchorHitRate"),
        reading_order_ned=metric(score, "reading_order_NED", "readingOrderNed"),
        table_teds=metric(score, "table_TEDS", "tableTeds"),
        dropped_region_count=int_metric(
            score, "dropped_region_count", "droppedRegionCount"
        ),
        silent_loss=silent_loss,
        html_file=f"docs/{slug(doc_id)}.html",
    )
    body = f"""
    <header class="top"><a class="back" href="../index.html">{icon("back")} Index</a><h1>{esc(doc_id)}</h1></header>
    {metric_bar(doc)}
    <main class="doc-grid">
      <section class="panel wide"><h2>S2 Layout + S4 Crops + S5 Recognition</h2>{page_sections}</section>
      <section class="panel"><h2>Golden Anchors</h2>{anchors}</section>
      <section class="panel"><h2>Reading Order</h2>{reading}</section>
      <section class="panel wide"><h2>Conservation Ledger</h2>{ledger_html}</section>
      <section class="panel wide"><h2>Extracted Text</h2><pre>{esc(extracted)}</pre></section>
    </main>"""
    doc_path = paths.out_dir / doc.html_file
    doc_path.parent.mkdir(parents=True, exist_ok=True)
    doc_path.write_text(shell(f"whitebox {doc_id}", body), encoding="utf-8")
    return doc


def render_page(paths: ReportPaths, doc_dir: Path, page_dir: Path) -> str:
    res = read_json(page_dir / "res.json")
    boxes = layout_boxes(res)
    regions = parsing_regions(res)
    layout = asset(paths, page_dir / "layout.png")
    s2 = render_layout(layout, boxes)
    crops = sorted(
        [p for p in page_dir.glob("*.png") if p.name != "layout.png"]
        + list((page_dir / "imgs").glob("*.png"))
    )
    crop_grid = "".join(img_link(paths, c, c.name, "crop") for c in crops) or missing(
        "MISSING_S4_CROPS"
    )
    recog = "".join(
        region_pair(paths, doc_dir, page_dir, r) for r in regions
    ) or missing("MISSING_S5_REGIONS")
    return f"<article class='page'><h3>{esc(page_dir.name)}</h3>{s2}<h4>S4 crops</h4><div class='thumb-grid'>{crop_grid}</div><h4>S5 recognition</h4><div class='regions'>{recog}</div></article>"


def render_layout(layout_uri: str, boxes: list[dict]) -> str:
    if not layout_uri:
        return missing("MISSING_LAYOUT_PNG")
    rows = (
        "".join(box_row(b) for b in boxes)
        or "<tr><td colspan='5'>MISSING_LAYOUT_BOXES</td></tr>"
    )
    return f"<div class='layout-pair'><a href='{layout_uri}'><img src='{layout_uri}' alt='layout overlay'></a><table><thead><tr><th>label</th><th>score</th><th>bbox</th><th>order</th><th>flag</th></tr></thead><tbody>{rows}</tbody></table></div>"


def box_row(box: dict) -> str:
    label = str(box.get("label") or "unknown")
    score = number(box.get("score"))
    flagged = (
        score is not None and score < LOW_SCORE or label.lower() in SUSPICIOUS_LABELS
    )
    bbox = box.get("bbox") or box.get("coordinate") or []
    cls = " class='risk'" if flagged else ""
    flag = (
        "LOW_SCORE"
        if score is not None and score < LOW_SCORE
        else ("SUSPICIOUS_CATEGORY" if flagged else "")
    )
    return f"<tr{cls}><td>{esc(label)}</td><td>{fmt(score)}</td><td><code>{esc(compact(bbox))}</code></td><td>{esc(str(box.get('order') or ''))}</td><td>{flag}</td></tr>"


def region_pair(paths: ReportPaths, doc_dir: Path, page_dir: Path, region: dict) -> str:
    rid = str(
        region.get("regionId") or region.get("block_id") or region.get("blockId") or ""
    )
    label = str(region.get("label") or region.get("block_label") or "region")
    crop = crop_path(doc_dir, page_dir, region, rid)
    text = region_text(region)
    bbox = (
        region.get("bbox") or region.get("block_bbox") or region.get("coordinate") or []
    )
    image = (
        img_link(paths, crop, rid or label, "region-img")
        if crop
        else "<div class='no-crop'>NO_CROP</div>"
    )
    return f"<article class='region'><div>{image}<code>{esc(rid)}</code><span>{esc(label)}</span><code>{esc(compact(bbox))}</code></div><pre>{esc(text)}</pre></article>"


def crop_path(doc_dir: Path, page_dir: Path, region: dict, rid: str) -> Path | None:
    raw = (
        region.get("cropPath")
        or region.get("crop_path")
        or region.get("imagePath")
        or region.get("img_path")
    )
    candidates = []
    if isinstance(raw, str) and raw:
        candidates += [doc_dir / raw, page_dir / raw]
    if rid:
        candidates += [page_dir / f"{rid}.png", page_dir / "crops" / f"{rid}.png"]
    for p in candidates:
        if p.exists() and p.is_file():
            return p
    return None


def render_anchors(golden: dict, extracted: str) -> str:
    rows = []
    for page in golden.get("pages", []):
        for anchor in page.get("textAnchors", []):
            if anchor.get("type") != "must_contain":
                continue
            value = str(anchor.get("value") or "")
            hit = value in extracted
            rows.append(
                f"<tr class='{'hit' if hit else 'miss'}'><td>p{anchor.get('page') or page.get('page') or ''}</td><td>{esc(value)}</td><td>{'HIT' if hit else 'MISS'}</td></tr>"
            )
    return (
        table("page", "anchor", "status", rows)
        if rows
        else missing("NO_MUST_CONTAIN_ANCHORS")
    )


def render_reading_order(golden: dict, score: dict, pages: list[Path]) -> str:
    predicted_by_page = {
        int(x.get("page") or 0): x.get("predicted", [])
        for x in score.get("readingOrderComparison", [])
    }
    rows = []
    for page in golden.get("pages", []):
        page_no = int(page.get("page") or 0)
        predicted = predicted_by_page.get(page_no) or predicted_order_from_res(
            pages, page_no
        )
        rows.append(
            f"<tr><td>p{page_no}</td><td>{esc(' > '.join(page.get('readingOrder') or []))}</td><td>{esc(' > '.join(predicted))}</td></tr>"
        )
    return table("page", "golden", "predicted", rows)


def render_ledger(ledger: dict) -> tuple[str, bool]:
    detected = int_metric(ledger, "detected") or 0
    recognized = int_metric(ledger, "recognized") or 0
    raw_dropped = ledger.get("dropped")
    dropped = (
        [x for x in raw_dropped if isinstance(x, dict)]
        if isinstance(raw_dropped, list)
        else []
    )
    silent = detected != recognized + len(dropped)
    rows = [
        f"<tr><td>{esc(str(x.get('regionId') or ''))}</td><td>{esc(str(x.get('label') or ''))}</td><td><code>{esc(compact(x.get('bbox') or []))}</code></td><td>{esc(str(x.get('reason') or ''))}</td></tr>"
        for x in dropped
    ]
    status = (
        "<span class='badge bad'>SILENT_LOSS</span>"
        if silent
        else "<span class='badge ok'>CONSERVED</span>"
    )
    return (
        f"<div class='ledger'><b>detected</b><span>{detected}</span><b>recognized</b><span>{recognized}</span><b>dropped</b><span>{len(dropped)}</span>{status}</div>{table('regionId', 'label', 'bbox', rows, 'reason')}",
        silent,
    )


def index_html(paths: ReportPaths, docs: list[DocReport]) -> str:
    rows = "".join(index_row(d) for d in docs)
    body = f"<header class='top'><h1>White-box Parse Acceptance</h1><p>{esc(paths.parser)} · {len(docs)} docs · run {esc(str(paths.run_dir))}</p><input id='q' placeholder='filter doc/category/gate' oninput='filterRows()'></header><main class='panel'><table id='docs'><thead><tr><th>docId</th><th>category</th><th>gate</th><th>anchor</th><th>ro_NED</th><th>table_TEDS</th><th>dropped</th><th>loss</th></tr></thead><tbody>{rows}</tbody></table></main>"
    return shell("whitebox index", body)


def index_row(doc: DocReport) -> str:
    cls = " class='risk'" if doc.silent_loss or doc.gate == "FAIL" else ""
    loss = "SILENT_LOSS" if doc.silent_loss else ""
    return f"<tr{cls}><td><a href='{attr(doc.html_file)}'>{esc(doc.doc_id)}</a></td><td>{esc(doc.category)}</td><td>{esc(doc.gate)}</td><td>{fmt(doc.anchor_hit_rate)}</td><td>{fmt(doc.reading_order_ned)}</td><td>{fmt(doc.table_teds)}</td><td>{doc.dropped_region_count if doc.dropped_region_count is not None else 'NA'}</td><td>{loss}</td></tr>"


def shell(title: str, body: str) -> str:
    return f"<!doctype html><html lang='zh-CN'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>{esc(title)}</title>{STYLE}<script>{SCRIPT}</script></head><body>{body}</body></html>"


STYLE: Final = """<style>:root{color-scheme:dark;--bg:#080a0f;--panel:#10141d;--panel2:#151b27;--text:#e7edf7;--muted:#8f9aaa;--line:#2a3445;--good:#32d583;--bad:#ff5c72;--warn:#f5c451;--accent:#66d9ef;--space:8px;--r:8px;--mono:'SFMono-Regular','JetBrains Mono',Consolas,monospace}*{box-sizing:border-box}body{margin:0;background:radial-gradient(circle at top left,#142033 0,#080a0f 42%);color:var(--text);font:13px/1.45 var(--mono)}a{color:var(--accent);text-decoration:none}a:hover{text-decoration:underline}.top{position:sticky;top:0;z-index:3;padding:16px 20px;background:rgba(8,10,15,.92);backdrop-filter:blur(14px);border-bottom:1px solid var(--line);display:flex;gap:16px;align-items:center;flex-wrap:wrap}.top h1{margin:0;font-size:20px}.top p{margin:0;color:var(--muted)}input{background:var(--panel);border:1px solid var(--line);color:var(--text);padding:8px 10px;border-radius:var(--r);min-width:320px}.panel{margin:16px;padding:16px;background:linear-gradient(180deg,var(--panel),#0d1118);border:1px solid var(--line);border-radius:var(--r)}.doc-grid{display:grid;grid-template-columns:minmax(0,1fr) minmax(360px,.55fr);gap:16px}.wide{grid-column:1/-1}.metrics{display:grid;grid-template-columns:repeat(6,minmax(120px,1fr));gap:8px;margin:16px}.metric{background:var(--panel2);border:1px solid var(--line);border-radius:var(--r);padding:10px}.metric b,.ledger b{display:block;color:var(--muted);font-size:11px;text-transform:uppercase}.metric span{font-size:20px}.page{border-top:1px solid var(--line);padding-top:16px;margin-top:16px}.layout-pair{display:grid;grid-template-columns:minmax(260px,420px) 1fr;gap:12px;align-items:start}.layout-pair img{width:100%;border:1px solid var(--line);background:#000}.thumb-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(130px,1fr));gap:8px}.thumb-grid img,.region-img{width:100%;max-height:170px;object-fit:contain;background:#05070a;border:1px solid var(--line);border-radius:var(--r)}.regions{display:grid;gap:8px}.region{display:grid;grid-template-columns:220px minmax(0,1fr);gap:10px;background:var(--panel2);border:1px solid var(--line);border-radius:var(--r);padding:8px}.region code{display:block;color:var(--muted);white-space:pre-wrap}table{width:100%;border-collapse:collapse}th,td{border-bottom:1px solid var(--line);padding:7px;text-align:left;vertical-align:top}th{color:var(--muted);font-size:11px;text-transform:uppercase;background:#111722}pre{margin:0;white-space:pre-wrap;word-break:break-word;max-height:420px;overflow:auto;background:#070a0f;border:1px solid var(--line);border-radius:var(--r);padding:10px}.risk,.miss{background:rgba(255,92,114,.12)}.hit{background:rgba(50,213,131,.10)}.badge{display:inline-flex;align-items:center;gap:6px;border:1px solid var(--line);border-radius:999px;padding:3px 8px}.ok{color:var(--good);border-color:rgba(50,213,131,.45)}.bad{color:var(--bad);border-color:rgba(255,92,114,.55)}.missing,.no-crop{color:var(--warn);border:1px dashed var(--line);padding:12px;border-radius:var(--r)}.ledger{display:grid;grid-template-columns:repeat(4,max-content);gap:8px 14px;align-items:center;margin-bottom:12px}.back{border:1px solid var(--line);border-radius:var(--r);padding:6px 10px}h2,h3,h4{margin:0 0 10px}@media(max-width:900px){.doc-grid,.layout-pair,.region{grid-template-columns:1fr}.metrics{grid-template-columns:repeat(2,1fr)}}svg{width:14px;height:14px;vertical-align:-2px}</style>"""
SCRIPT: Final = "function filterRows(){const q=document.getElementById('q').value.toLowerCase();document.querySelectorAll('#docs tbody tr').forEach(r=>r.style.display=r.innerText.toLowerCase().includes(q)?'':'none')}"


def metric_bar(doc: DocReport) -> str:
    items = [
        ("docId", doc.doc_id),
        ("category", doc.category),
        ("anchor_hit_rate", fmt(doc.anchor_hit_rate)),
        ("reading_order_NED", fmt(doc.reading_order_ned)),
        ("table_TEDS", fmt(doc.table_teds)),
        ("dropped_region_count", str(doc.dropped_region_count or 0)),
    ]
    return (
        "<section class='metrics'>"
        + "".join(
            f"<div class='metric'><b>{esc(k)}</b><span>{esc(v)}</span></div>"
            for k, v in items
        )
        + "</section>"
    )


def layout_boxes(res: dict) -> list[dict]:
    boxes = (
        res.get("layout_det_res", {}).get("boxes")
        or res.get("res", {}).get("layout_det_res", {}).get("boxes")
        or []
    )
    return boxes if isinstance(boxes, list) else []


def parsing_regions(res: dict) -> list[dict]:
    regions = (
        res.get("parsing_res_list")
        or res.get("res", {}).get("parsing_res_list")
        or res.get("regions")
        or []
    )
    return regions if isinstance(regions, list) else []


def predicted_order_from_res(pages: list[Path], page_no: int) -> list[str]:
    page = next((p for p in pages if page_sort(p) == page_no), None)
    if page is None:
        return []
    regions = parsing_regions(read_json(page / "res.json"))
    ordered = sorted(
        regions, key=lambda r: int(r.get("block_order") or r.get("order") or 999999)
    )
    return [
        label_for(str(r.get("block_label") or r.get("label") or "text"))
        for r in ordered
    ]


def label_for(label: str) -> str:
    labels = {
        "title": "title",
        "table": "table",
        "figure": "figure",
        "image": "figure",
        "formula": "formula",
        "algorithm": "text",
    }
    return labels.get(label, "text")


def region_text(region: dict) -> str:
    parts = [
        region.get(k)
        for k in ("text", "html", "latex", "block_content", "block_html", "block_latex")
        if region.get(k)
    ]
    return "\n\n".join(str(p) for p in parts)


def read_json(path: Path) -> dict:
    if not path.exists():
        return {}
    with path.open(encoding="utf-8") as handle:
        data = json.load(handle)
    return data if isinstance(data, dict) else {}


def read_text(path: Path) -> str:
    return path.read_text(encoding="utf-8") if path.exists() else ""


def asset(paths: ReportPaths, path: Path) -> str:
    return (
        attr(path.relative_to(paths.out_dir).as_posix())
        if False
        else attr(path.resolve().as_uri())
        if path.exists()
        else ""
    )


def img_link(paths: ReportPaths, path: Path, alt: str, cls: str) -> str:
    uri = asset(paths, path)
    return (
        f"<a href='{uri}'><img class='{cls}' src='{uri}' alt='{attr(alt)}'></a>"
        if uri
        else missing("MISSING_IMAGE")
    )


def table(a: str, b: str, c: str, rows: list[str], d: str | None = None) -> str:
    heads = [a, b, c] + ([d] if d else [])
    body = (
        "".join(rows)
        if rows
        else f"<tr><td colspan='{len(heads)}'>{missing('EMPTY')}</td></tr>"
    )
    return (
        "<table><thead><tr>"
        + "".join(f"<th>{esc(h)}</th>" for h in heads)
        + "</tr></thead><tbody>"
        + body
        + "</tbody></table>"
    )


def page_sort(path: Path) -> int:
    match = re.search(r"(\d+)$", path.name)
    return int(match.group(1)) if match else 0


def metric(data: dict, *keys: str) -> float | None:
    for key in keys:
        value = number(data.get(key))
        if value is not None:
            return value
    return None


def int_metric(data: dict, *keys: str) -> int | None:
    value = metric(data, *keys)
    return int(value) if value is not None else None


def number(value: object) -> float | None:  # noqa: OBJECT_OK
    return float(value) if isinstance(value, int | float) else None


def compact(value: object) -> str:  # noqa: OBJECT_OK
    return json.dumps(value, ensure_ascii=False, separators=(",", ":"))


def fmt(value: float | None) -> str:
    return "NA" if value is None else f"{value:.4f}"


def slug(value: str) -> str:
    return re.sub(r"[^A-Za-z0-9._-]", "_", value)


def esc(value: str) -> str:
    return html.escape(value, quote=False)


def attr(value: str) -> str:
    return html.escape(value, quote=True)


def missing(value: str) -> str:
    return f"<span class='missing'>{esc(value)}</span>"


def icon(name: str) -> str:
    if name == "back":
        return "<svg viewBox='0 0 24 24' fill='none' stroke='currentColor' stroke-width='2'><path d='M19 12H5'/><path d='m12 19-7-7 7-7'/></svg>"
    return ""


if __name__ == "__main__":
    main()
