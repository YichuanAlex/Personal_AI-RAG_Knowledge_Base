"""
PaddleOCR-VL 文档解析 pipeline HTTP 服务。

架构角色:Java PaddleOcrVlEngine 通过 HTTP 调用本服务。
本服务用 PaddleOCR 官方 pipeline 做 layout 检测 + 图区域裁切 + markdown 编排,
VL 识别复用常驻的 llama-server (OpenAI 兼容端点)。

- 文字/标题/表格/公式区域 -> VL 识别为 markdown/HTML/LaTeX
- 图片/流程图区域 -> 裁切成 PNG 存盘,markdown 内以 ![](imgs/xxx.png) 占位
  (不做文字 OCR,避免流程图被识别成错乱重复文本污染 RAG)

v2: 产出结构化 regions 数组替代 markdown 正则反推; 每页 ledger 做逐区域守恒对账。

并发模型:
- llama-server 通过 --parallel N(devctl.sh OCR_LLAMA_PARALLEL,默认 3)提供 N 个并发槽位
- 本服务用 uvicorn --workers N(OCR_PIPELINE_WORKERS,默认 3)多进程,
  每 worker 独立 _pipeline 实例(懒加载),无需加锁
- 每个 worker 内存代价约 500MB-1GB(layout 模型 + pipeline overhead)

环境变量:
- OCR_VL_SERVER_URL: llama-server OpenAI 端点,默认 http://127.0.0.1:8127/v1
- OCR_OUTPUT_DIR:   裁切图输出根目录,默认 ./.run/data/rag-parse
- OCR_DEVICE:       cpu / gpu:0,默认 cpu
- OCR_MAX_PAGES:    单文档最大页数,默认 200

启动:
  uvicorn server:app --host 127.0.0.1 --port 8128
"""

import base64
import json
import logging
import os
import re
import tempfile
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor, as_completed
from typing import Optional

from fastapi import FastAPI, UploadFile, File, Form, HTTPException
from fastapi.responses import JSONResponse, StreamingResponse
from pydantic import BaseModel
import uvicorn

SERVER_URL = os.environ.get("OCR_VL_SERVER_URL", "http://127.0.0.1:8127/v1")
OUTPUT_DIR = Path(os.environ.get("OCR_OUTPUT_DIR", "./.run/data/rag-parse")).resolve()
RUN_ID = os.environ.get("OCR_RUN_ID") or datetime.now(timezone.utc).strftime(
    "%Y%m%dT%H%M%SZ"
)
RUN_OUTPUT_DIR = OUTPUT_DIR / RUN_ID
DEVICE = os.environ.get("OCR_DEVICE", "cpu")
MAX_PAGES = int(os.environ.get("OCR_MAX_PAGES", "200"))
KEEP_HEADER_FOOTER = os.environ.get("KEEP_HEADER_FOOTER", "true").lower() == "true"
PAGE_CONCURRENCY = int(os.environ.get("OCR_PAGE_CONCURRENCY", "3"))

# --- layout detection parameters (environment-driven) ---


def _parse_env_bool(key, default):
    val = os.environ.get(key)
    if val is None:
        return default
    return val.lower() in ("true", "1", "yes", "on")


def _parse_env_float(key, default):
    val = os.environ.get(key)
    if val is None:
        return default
    try:
        return float(val)
    except (ValueError, TypeError):
        logging.warning("env %s=%s invalid float, using default %s", key, val, default)
        return default


# 内置最优版面参数(经 layout_probe 参数扫描确认: threshold=0.2/nms/unclip=1.05
# 覆盖率最高且补回底部漏检)。环境变量仅作覆盖用,不设则走这套内置默认。
_DEFAULT_LAYOUT_THRESHOLD = 0.2
_DEFAULT_LAYOUT_NMS = True
_DEFAULT_LAYOUT_UNCLIP_RATIO = 1.05


def _parse_layout_threshold(default=_DEFAULT_LAYOUT_THRESHOLD):
    val = os.environ.get("OCR_LAYOUT_THRESHOLD")
    if val is None:
        return default
    val = val.strip()
    if val.startswith("{"):
        try:
            return json.loads(val)
        except json.JSONDecodeError:
            logging.warning("OCR_LAYOUT_THRESHOLD invalid JSON: %s, using default", val)
            return default
    try:
        return float(val)
    except (ValueError, TypeError):
        logging.warning("OCR_LAYOUT_THRESHOLD invalid float: %s, using default", val)
        return default


OCR_LAYOUT_THRESHOLD = _parse_layout_threshold()
OCR_LAYOUT_NMS = _parse_env_bool("OCR_LAYOUT_NMS", _DEFAULT_LAYOUT_NMS)
OCR_LAYOUT_UNCLIP_RATIO = _parse_env_float(
    "OCR_LAYOUT_UNCLIP_RATIO", _DEFAULT_LAYOUT_UNCLIP_RATIO
)
OCR_LAYOUT_MERGE_MODE = os.environ.get("OCR_LAYOUT_MERGE_MODE") or None
OCR_MERGE_LAYOUT_BLOCKS = _parse_env_bool("OCR_MERGE_LAYOUT_BLOCKS", None)
OCR_COVERAGE_MIN_RATIO = _parse_env_float("OCR_COVERAGE_MIN_RATIO", 0.85)

# 绕过本地代理直连 llama-server
for k in (
    "http_proxy",
    "https_proxy",
    "all_proxy",
    "HTTP_PROXY",
    "HTTPS_PROXY",
    "ALL_PROXY",
):
    os.environ.pop(k, None)
os.environ.setdefault("no_proxy", "127.0.0.1,localhost")
os.environ.setdefault("NO_PROXY", "127.0.0.1,localhost")

app = FastAPI(title="PaddleOCR-VL Pipeline Service")

_pipeline = None


def _safe_unlink(path: str, retries: int = 5, delay: float = 0.2) -> None:
    """Windows 下临时文件可能被 pipeline 子线程占用，重试删除。"""
    for i in range(retries):
        try:
            if os.path.exists(path):
                os.unlink(path)
            return
        except PermissionError:
            if i == retries - 1:
                logging.warning("Failed to unlink temp file %s after %d retries", path, retries)
                return
            time.sleep(delay * (i + 1))


def _doc_output_dir(doc_id: str) -> Path:
    RUN_OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    _update_latest_symlink()
    return RUN_OUTPUT_DIR / doc_id


def _update_latest_symlink() -> None:
    latest = OUTPUT_DIR / "latest"
    try:
        if latest.is_symlink():
            latest.unlink()
        if not latest.exists():
            latest.symlink_to(RUN_OUTPUT_DIR, target_is_directory=True)
    except OSError:
        pass


_MAGIC_SUFFIXES = (
    (b"%PDF-", ".pdf"),
    (b"\x89PNG\r\n\x1a\n", ".png"),
    (b"\xff\xd8\xff", ".jpg"),
    (b"GIF87a", ".gif"),
    (b"GIF89a", ".gif"),
    (b"BM", ".bmp"),
    (b"II*\x00", ".tiff"),
    (b"MM\x00*", ".tiff"),
)


def _detect_suffix(raw: bytes, filename: Optional[str]) -> str:
    for magic, suffix in _MAGIC_SUFFIXES:
        if raw[: len(magic)] == magic:
            return suffix
    name_suffix = Path(filename or "").suffix
    return name_suffix if name_suffix else ".pdf"


def _build_layout_kwargs():
    kwargs = {}
    if OCR_LAYOUT_THRESHOLD is not None:
        kwargs["layout_threshold"] = OCR_LAYOUT_THRESHOLD
    if OCR_LAYOUT_NMS is not None:
        kwargs["layout_nms"] = OCR_LAYOUT_NMS
    if OCR_LAYOUT_UNCLIP_RATIO is not None:
        kwargs["layout_unclip_ratio"] = OCR_LAYOUT_UNCLIP_RATIO
    if OCR_LAYOUT_MERGE_MODE is not None:
        kwargs["layout_merge_bboxes_mode"] = OCR_LAYOUT_MERGE_MODE
    if OCR_MERGE_LAYOUT_BLOCKS is not None:
        kwargs["merge_layout_blocks"] = OCR_MERGE_LAYOUT_BLOCKS
    # 页眉/页脚保留到 markdown：PaddleOCR-VL 默认 markdown_ignore_labels 会丢弃
    # header/footer，传空列表则全部保留（页眉对下游切块有语义作用）。
    if KEEP_HEADER_FOOTER:
        kwargs["markdown_ignore_labels"] = []
    return kwargs


def get_pipeline():
    """懒加载 pipeline,进程内单例。"""
    global _pipeline
    if _pipeline is None:
        from paddleocr import PaddleOCRVL

        _pipeline = PaddleOCRVL(
            device=DEVICE,
            vl_rec_backend="llama-cpp-server",
            vl_rec_server_url=SERVER_URL,
        )
    return _pipeline


@app.get("/health")
def health():
    return {"status": "ok", "vl_server": SERVER_URL, "device": DEVICE}


@app.post("/parse")
async def parse(
    file: UploadFile = File(...),
    doc_id: str = Form(...),
    max_pages: Optional[int] = Form(None),
):
    """multipart 上传解析。"""
    raw = await file.read()
    return JSONResponse(_do_parse(raw, file.filename, doc_id, max_pages))


class ParseJsonRequest(BaseModel):
    docId: str
    fileName: Optional[str] = "document.pdf"
    contentBase64: str
    maxPages: Optional[int] = None


@app.post("/parse-json")
def parse_json(req: ParseJsonRequest):
    """base64 JSON 解析(供 Java 端调用,避开 multipart 兼容问题)。"""
    raw = base64.b64decode(req.contentBase64)
    return JSONResponse(_do_parse(raw, req.fileName, req.docId, req.maxPages))


@app.post("/parse-stream")
def parse_stream(req: ParseJsonRequest):
    raw = base64.b64decode(req.contentBase64)

    def emit():
        for event in _do_parse_events(raw, req.fileName, req.docId, req.maxPages):
            yield json.dumps(event, ensure_ascii=False) + "\n"

    return StreamingResponse(emit(), media_type="application/x-ndjson")


def _process_page(res, doc_out: Path, page_no: int):
    """Process a single page: save markdown, extract regions, collect images."""
    page_dir = doc_out / f"page_{page_no}"
    page_dir.mkdir(parents=True, exist_ok=True)
    res.save_to_markdown(str(page_dir / "page.md"))
    md_file = page_dir / "page.md"
    markdown = md_file.read_text(encoding="utf-8") if md_file.exists() else ""

    regions, ledger = _extract_structured_regions(res, page_dir, doc_out, page_no)

    page_img = _extract_page_image(res)
    _coverage_guard(res, regions, page_img, page_dir, doc_out, page_no, ledger)

    imgs = []
    imgs_dir = page_dir / "imgs"
    if imgs_dir.exists():
        for img in sorted(imgs_dir.iterdir()):
            if img.is_file():
                imgs.append(str(img.relative_to(doc_out)))

    return {
        "page": page_no,
        "markdown": markdown,
        "images": imgs,
        "regions": regions,
        "ledger": ledger,
    }


def _do_parse(
    raw: bytes, filename: Optional[str], doc_id: str, max_pages: Optional[int]
):
    t0 = time.time()
    cap = min(max_pages or MAX_PAGES, MAX_PAGES)

    doc_out = _doc_output_dir(doc_id)
    doc_out.mkdir(parents=True, exist_ok=True)

    suffix = _detect_suffix(raw, filename)
    tmp_path = None
    try:
        with tempfile.NamedTemporaryFile(suffix=suffix, delete=False) as tmp:
            tmp.write(raw)
            tmp_path = tmp.name

        pipeline = get_pipeline()
        output = pipeline.predict(tmp_path, **_build_layout_kwargs())

        res_list = []
        for res in output:
            if len(res_list) >= cap:
                break
            res_list.append(res)

        results = []
        with ThreadPoolExecutor(max_workers=PAGE_CONCURRENCY) as executor:
            futures = {
                executor.submit(_process_page, res, doc_out, i + 1): i
                for i, res in enumerate(res_list)
            }
            for future in as_completed(futures):
                results.append(future.result())

        results.sort(key=lambda p: p["page"])
        pages = results

        _write_doc_ledger(doc_out, pages)

        return {
            "docId": doc_id,
            "pageCount": len(pages),
            "pages": pages,
            "imageDir": str(doc_out),
            "elapsedMs": int((time.time() - t0) * 1000),
        }
    except Exception as e:
        logging.error("parse failed: %s", e, exc_info=True)
        raise HTTPException(status_code=500, detail=f"parse failed: {e}")
    finally:
        if tmp_path:
            _safe_unlink(tmp_path)


def _do_parse_events(
    raw: bytes, filename: Optional[str], doc_id: str, max_pages: Optional[int]
):
    t0 = time.time()
    cap = min(max_pages or MAX_PAGES, MAX_PAGES)
    doc_out = _doc_output_dir(doc_id)
    doc_out.mkdir(parents=True, exist_ok=True)

    suffix = _detect_suffix(raw, filename)
    tmp_path = None
    yield {
        "type": "job.started",
        "docId": doc_id,
        "fileName": filename or "document.pdf",
        "at": int(time.time() * 1000),
    }
    try:
        with tempfile.NamedTemporaryFile(suffix=suffix, delete=False) as tmp:
            tmp.write(raw)
            tmp_path = tmp.name

        pipeline = get_pipeline()
        output = pipeline.predict(tmp_path, **_build_layout_kwargs())
        res_list = []
        for res in output:
            if len(res_list) >= cap:
                break
            res_list.append(res)

        raw_results = []
        with ThreadPoolExecutor(max_workers=PAGE_CONCURRENCY) as executor:
            futures = {
                executor.submit(_process_page, res, doc_out, i + 1): i
                for i, res in enumerate(res_list)
            }
            for future in as_completed(futures):
                raw_results.append(future.result())

        raw_results.sort(key=lambda p: p["page"])
        pages = raw_results

        for p in pages:
            page_no = p["page"]
            regions = p["regions"]
            markdown = p["markdown"]
            yield {
                "type": "page.started",
                "docId": doc_id,
                "page": page_no,
                "at": int(time.time() * 1000),
            }

            for r in regions:
                yield {
                    "type": "block.detected",
                    "docId": doc_id,
                    "page": page_no,
                    "blockType": r["label"],
                    "bbox": r["bbox"],
                    "confidence": r["score"],
                    "regionId": r["regionId"],
                    "at": int(time.time() * 1000),
                }

            for r in regions:
                yield {
                    "type": "block.parsed",
                    "docId": doc_id,
                    "page": page_no,
                    "blockType": r["label"],
                    "regionId": r["regionId"],
                    "bbox": r["bbox"],
                    "markdown": r.get("text"),
                    "html": r.get("html"),
                    "imagePath": r["cropPath"]
                    if r["label"] in ("figure", "image")
                    else None,
                    "confidence": r["score"],
                    "at": int(time.time() * 1000),
                }

            yield {
                "type": "page.completed",
                "docId": doc_id,
                "page": page_no,
                "chars": len(markdown),
                "at": int(time.time() * 1000),
            }

        _write_doc_ledger(doc_out, pages)

        yield {
            "type": "job.completed",
            "docId": doc_id,
            "pageCount": len(pages),
            "pages": pages,
            "imageDir": str(doc_out),
            "elapsedMs": int((time.time() - t0) * 1000),
            "at": int(time.time() * 1000),
        }
    except Exception as e:
        logging.error("parse stream failed: %s", e, exc_info=True)
        yield {
            "type": "job.failed",
            "docId": doc_id,
            "error": f"parse failed: {e}",
            "at": int(time.time() * 1000),
        }
    finally:
        if tmp_path:
            _safe_unlink(tmp_path)


def _extract_structured_regions(res, page_dir: Path, doc_out: Path, page_no: int):
    """从 pipeline 结果提取结构化区域 + 落盘中间产物 + 出 ledger。

    返回 (regions_list, ledger_dict)。
    """
    from PIL import Image

    regions = []
    dropped = []
    detected = 0

    crop_dir = page_dir / "crops"
    crop_dir.mkdir(parents=True, exist_ok=True)
    recognized_dir = page_dir / "recognized"
    recognized_dir.mkdir(parents=True, exist_ok=True)

    # 落盘 raw res.json
    try:
        d = res.json if hasattr(res, "json") else {}
        raw_json_path = page_dir / "res.json"
        raw_json_path.write_text(
            json.dumps(d, ensure_ascii=False, indent=2), encoding="utf-8"
        )
    except Exception:
        d = {}

    # 落盘版面检测叠加图
    try:
        if hasattr(res, "save_to_img"):
            res.save_to_img(str(page_dir / "layout.png"))
    except Exception:
        pass

    res_data = d.get("res", d)
    boxes = (res_data.get("layout_det_res", {}) or {}).get("boxes", [])
    parsing_blocks = res_data.get("parsing_res_list", []) or []
    ignored_labels = set(
        (res_data.get("model_settings", {}) or {}).get("markdown_ignore_labels", [])
        or []
    )
    if not boxes:
        return regions, {
            "detected": 0,
            "recognized": 0,
            "dropped": [],
            "ignored": [],
            "status": "OK",
            "coverageRatio": 0.0,
            "coverageStatus": "COVERAGE_GAP",
            "recovered": 0,
        }

    # 获取原始页图用于裁切(含 pypdfium2 兜底渲染,避免 res.img 为 None 时全页无裁切)
    page_img = _extract_page_image(res)

    ignored = []
    for idx, b in enumerate(boxes):
        detected += 1
        label = b.get("label", "unknown")
        score = float(b.get("score", b.get("confidence", 0)) or 0)
        coord = b.get("coordinate") or b.get("bbox") or b.get("box")
        bbox = _normalize_bbox(coord)
        parse_block = _matching_parse_block(parsing_blocks, idx, label, bbox)
        reading_order_idx = (
            b.get("reading_order_index")
            or b.get("order")
            or (parse_block or {}).get("block_order")
            or idx
        )

        region_id = f"page_{page_no}_r{idx}"
        norm_label = _normalize_label(label)
        is_ignored_label = label in ignored_labels
        if is_ignored_label and not KEEP_HEADER_FOOTER:
            ignored.append(
                {
                    "regionId": region_id,
                    "label": norm_label,
                    "rawLabel": label,
                    "bbox": bbox,
                    "reason": "ignored non-content layout label",
                }
            )
            continue

        # 裁切区域
        crop_path = _crop_region(
            page_img, bbox, crop_dir, region_id, label, page_dir, doc_out
        )

        region = {
            "regionId": region_id,
            "label": norm_label,
            "bbox": bbox,
            "score": score,
            "readingOrderIndex": reading_order_idx,
            "cropPath": crop_path,
        }
        if is_ignored_label:
            region["ignoredByLayout"] = True
            region["rawLabel"] = label

        # 识别文本
        rec_text = (
            b.get("text")
            or b.get("rec_text")
            or b.get("content")
            or b.get("markdown")
            or (parse_block or {}).get("block_content")
        )
        rec_html = b.get("html") or b.get("rec_html") or (parse_block or {}).get("html")
        rec_latex = b.get("latex") or b.get("rec_latex") or b.get("formula")

        if norm_label == "table":
            if rec_html:
                region["html"] = rec_html
            if rec_text and not rec_html:
                region["text"] = rec_text
        elif norm_label == "formula":
            if rec_latex:
                region["latex"] = rec_latex
            if rec_text:
                region["text"] = rec_text
        elif norm_label in ("figure", "image"):
            pass
        else:
            if rec_text:
                region["text"] = rec_text

        if rec_text or rec_html or rec_latex:
            _save_recognized(recognized_dir, region_id, rec_text, rec_html, rec_latex)

        if (
            norm_label not in ("figure", "image")
            and not (rec_text or rec_html or rec_latex)
            and not is_ignored_label
        ):
            dropped.append(
                {
                    "regionId": region_id,
                    "label": norm_label,
                    "bbox": bbox,
                    "reason": "no recognition output from VL backend",
                }
            )

        regions.append(region)

    recognized = len(regions) - len(dropped)
    status = (
        "OK" if detected == recognized + len(dropped) + len(ignored) else "SILENT_LOSS"
    )

    ledger = {
        "detected": detected,
        "recognized": recognized,
        "dropped": dropped,
        "ignored": ignored,
        "status": status,
        "coverageRatio": 0.0,
        "coverageStatus": "COVERAGE_GAP",
        "recovered": 0,
    }

    regions.sort(key=lambda r: r.get("readingOrderIndex", 0))

    return regions, ledger


# ---------------------------------------------------------------------------
# coverage guard — detects layout-model omissions and backfills missing regions
# ---------------------------------------------------------------------------


def _extract_page_image(res):
    """Pull the page image as PIL Image for cropping.

    1) 优先用 result 对象的运行时 img 属性(numpy)。
    2) img 拿不到时(常见)回退: 用 res 里的 input_path/page_index/width
       通过 pypdfium2 按管线像素宽重渲染源页,坐标与 bbox 一致。
    """
    from PIL import Image

    try:
        raw = getattr(res, "img", None)
        if raw is not None and hasattr(raw, "shape"):
            return Image.fromarray(raw)
    except Exception:
        pass

    try:
        d = res.json if hasattr(res, "json") else {}
        rd = d.get("res", d) if isinstance(d, dict) else {}
        input_path = rd.get("input_path")
        page_index = int(rd.get("page_index", 0) or 0)
        target_w = int(rd.get("width", 0) or 0)
        if not input_path or not os.path.exists(input_path) or target_w <= 0:
            return None
        import pypdfium2 as pdfium

        pdf = pdfium.PdfDocument(input_path)
        page = pdf[page_index]
        page_w = page.get_size()[0]
        scale = target_w / page_w if page_w else 2.0
        return page.render(scale=scale).to_pil().convert("RGB")
    except Exception as e:
        logging.warning("page image fallback render failed: %s", e)
        return None


def _estimate_text_column(existing_boxes, page_width):
    """Estimate main text-column x-range from existing detection boxes.

    Returns (x_min, x_max) in pixels. Defaults to inner 90% of page width
    when too few boxes exist.
    """
    if not existing_boxes:
        margin = int(page_width * 0.05)
        return margin, page_width - margin

    lefts = [b[0] for b in existing_boxes if len(b) >= 4]
    rights = [b[2] for b in existing_boxes if len(b) >= 4]
    if not lefts:
        margin = int(page_width * 0.05)
        return margin, page_width - margin

    lefts.sort()
    rights.sort(reverse=True)
    x_min = max(int(lefts[0]), int(page_width * 0.03))
    x_max = min(int(rights[0]), int(page_width * 0.97))
    return x_min, x_max


def _compute_coverage_ratio(regions, x_min, x_max, w, h):
    """页面纵向被正文列内容框覆盖的比例(0-1)。

    以行为单位: 主文列 x 范围内任一 region 落在该行即记为已覆盖,
    返回 已覆盖行数 / 页高。用于发现被漏检的竖直空档带。
    """
    if x_max <= x_min or h <= 0:
        return 0.0

    covered = [False] * h
    for r in regions:
        bbox = r.get("bbox")
        if not bbox or len(bbox) < 4:
            continue
        x1, y1, x2, y2 = [int(v) for v in bbox[:4]]
        if x2 < x_min or x1 > x_max:
            continue
        lo = max(0, y1)
        hi = min(h - 1, y2)
        for y in range(lo, hi + 1):
            covered[y] = True

    return sum(covered) / h


_COVERAGE_DETECTOR = None  # singleton, shared across threads (read-only after init)


def _get_coverage_detector():
    """Lazy-load standalone LayoutDetection with low threshold for sensitivity."""
    global _COVERAGE_DETECTOR
    if _COVERAGE_DETECTOR is None:
        from paddleocr import LayoutDetection

        _COVERAGE_DETECTOR = LayoutDetection(
            img_size=None,
            threshold=0.1,
            layout_nms=False,
            layout_unclip_ratio=1.0,
            layout_merge_bboxes_mode=None,
        )
    return _COVERAGE_DETECTOR


def _insert_regions_by_y(regions, new_regions):
    """Insert new regions into the list sorted by bbox y1, assigning readingOrderIndex.

    Preserves existing region ordering; new regions get fractional readingOrderIndex
    between their vertical neighbours.
    """
    for nr in sorted(new_regions, key=lambda r: r["bbox"][1]):
        new_y1 = nr["bbox"][1]
        insert_at = len(regions)
        for i, r in enumerate(regions):
            if r["bbox"][1] > new_y1:
                insert_at = i
                break

        if insert_at == 0:
            nr["readingOrderIndex"] = (
                regions[0]["readingOrderIndex"] - 1 if regions else 0
            )
        elif insert_at >= len(regions):
            nr["readingOrderIndex"] = regions[-1]["readingOrderIndex"] + 1
        else:
            left_ri = regions[insert_at - 1]["readingOrderIndex"]
            right_ri = regions[insert_at]["readingOrderIndex"]
            nr["readingOrderIndex"] = (left_ri + right_ri) / 2

        regions.insert(insert_at, nr)


def _finalize_coverage_ledger(ledger, coverage_ratio, recovered_count, has_gap=False):
    """Update per-page ledger with coverage fields.

    coverageRatio 为纯信息指标(纵向被内容覆盖比例)。coverageStatus 只在存在
    "显著未覆盖空档带"(经 _coverage_guard 判定)时才报 COVERAGE_GAP,避免正常
    行间距/页边距导致裸比率偏低而误报。
    """
    ledger["coverageRatio"] = round(coverage_ratio, 4)
    ledger["recovered"] = recovered_count
    ledger["coverageStatus"] = "COVERAGE_GAP" if has_gap else "OK"


def _coverage_guard(res, regions, page_img, page_dir, doc_out, page_no, ledger):
    """Detect uncovered text areas and backfill regions via standalone LayoutDetection.

    Strategy: build vertical coverage mask of existing bboxes in the main text
    column, find gap bands, re-detect within each band using a low-threshold
    LayoutDetection, map sub-boxes back to page coordinates, and insert them
    as coverage-guard regions.
    """
    if page_img is None:
        _finalize_coverage_ledger(ledger, 1.0, 0)
        return

    import numpy as np

    w, h = page_img.width, page_img.height
    page_area = w * h

    existing_boxes = [r["bbox"] for r in regions if r.get("bbox")]
    x_min, x_max = _estimate_text_column(existing_boxes, w)
    col_width = x_max - x_min
    if col_width <= 0:
        _finalize_coverage_ledger(ledger, 1.0, 0)
        return

    # build vertical coverage mask
    covered = [False] * h
    for y in range(h):
        for bbox in existing_boxes:
            if len(bbox) < 4:
                continue
            bx1, by1, bx2, by2 = [int(v) for v in bbox[:4]]
            if by1 <= y <= by2 and not (bx2 < x_min or bx1 > x_max):
                covered[y] = True
                break

    # find contiguous uncovered bands
    bands = []
    in_gap = False
    gap_start = 0
    for y in range(h):
        if not covered[y]:
            if not in_gap:
                gap_start = y
                in_gap = True
        else:
            if in_gap:
                bands.append((gap_start, y - 1))
                in_gap = False
    if in_gap:
        bands.append((gap_start, h - 1))

    min_height = 25
    min_area_ratio = 0.01
    significant = [
        (y1, y2)
        for y1, y2 in bands
        if (y2 - y1 + 1) > min_height
        and (y2 - y1 + 1) * col_width > page_area * min_area_ratio
    ]

    if not significant:
        cov_ratio = _compute_coverage_ratio(regions, x_min, x_max, w, h)
        _finalize_coverage_ledger(ledger, cov_ratio, 0)
        return

    detector = _get_coverage_detector()
    crop_dir = page_dir / "crops"
    crop_dir.mkdir(parents=True, exist_ok=True)
    recovered_regions = []
    recovered_count = 0
    base_region_id = len(regions)

    for band_y1, band_y2 in significant:
        try:
            band_img = page_img.crop((x_min, band_y1, x_max, band_y2))
        except Exception:
            continue

        try:
            det_result = detector.predict(np.array(band_img))
        except Exception:
            continue

        sub_boxes = []
        if isinstance(det_result, dict):
            sub_boxes = det_result.get("boxes", []) or []
        elif isinstance(det_result, list):
            sub_boxes = det_result

        for sub_box in sub_boxes:
            sub_label = sub_box.get("label", "text")
            sub_score_raw = sub_box.get("score", sub_box.get("confidence", 0))
            sub_score = float(sub_score_raw) if sub_score_raw is not None else 0.0
            sub_coord = (
                sub_box.get("coordinate") or sub_box.get("bbox") or sub_box.get("box")
            )
            sub_bbox = _normalize_bbox(sub_coord)
            if sub_bbox is None:
                continue

            # map sub-box to full-page coordinates
            page_bbox = [
                sub_bbox[0] + x_min,
                sub_bbox[1] + band_y1,
                sub_bbox[2] + x_min,
                sub_bbox[3] + band_y1,
            ]

            norm_label = _normalize_label(sub_label)
            region_id = f"page_{page_no}_r{base_region_id + recovered_count}_cg"
            recovered_count += 1

            crop_path = _crop_region(
                page_img, page_bbox, crop_dir, region_id, norm_label, page_dir, doc_out
            )

            region = {
                "regionId": region_id,
                "label": norm_label,
                "bbox": page_bbox,
                "score": sub_score,
                "readingOrderIndex": page_bbox[1],
                "cropPath": crop_path,
                "source": "coverage_guard",
            }

            rec_text = (
                sub_box.get("text")
                or sub_box.get("rec_text")
                or sub_box.get("content")
                or sub_box.get("markdown")
            )
            if rec_text:
                region["text"] = rec_text

            # non-figure regions without text go to dropped
            if norm_label not in ("figure", "image") and not rec_text:
                drop_entry = {
                    "regionId": region_id,
                    "label": norm_label,
                    "bbox": page_bbox,
                    "reason": "coverage guard: no recognition (score={:.3f})".format(
                        sub_score
                    ),
                }
                ledger.setdefault("dropped", [])
                ledger["dropped"].append(drop_entry)

            recovered_regions.append(region)

    if recovered_regions:
        _insert_regions_by_y(regions, recovered_regions)
        ledger["detected"] = ledger["detected"] + recovered_count
        ledger["recognized"] = len(regions)
        dropped_count = len(ledger.get("dropped", []))
        ignored_count = len(ledger.get("ignored", []))
        ledger["status"] = (
            "OK"
            if ledger["detected"]
            == ledger["recognized"] + dropped_count + ignored_count
            else "SILENT_LOSS"
        )

    # 仅当兜底真的补回了内容(recovered>0)才判为 COVERAGE_GAP;显著空档带若重检
    # 无内容(纯留白/页边距)则视为 OK,避免误报。
    cov_ratio = _compute_coverage_ratio(regions, x_min, x_max, w, h)
    _finalize_coverage_ledger(
        ledger, cov_ratio, recovered_count, has_gap=recovered_count > 0
    )

    # ---------------------------------------------------------------------------
    # layout box -> parsing block helpers (unchanged)
    # ---------------------------------------------------------------------------


def _matching_parse_block(blocks, idx, label, bbox):
    """Find PaddleOCR-VL parsing_res_list item for a layout box."""
    if not isinstance(blocks, list) or not blocks:
        return None
    if idx < len(blocks) and isinstance(blocks[idx], dict):
        return blocks[idx]
    for candidate in blocks:
        if not isinstance(candidate, dict):
            continue
        if candidate.get("block_label") != label:
            continue
        if _same_bbox(candidate.get("block_bbox"), bbox):
            return candidate
    return None


def _same_bbox(a, b):
    if not isinstance(a, list) or not isinstance(b, list) or len(a) != 4 or len(b) != 4:
        return False
    return all(abs(float(x) - float(y)) <= 2.0 for x, y in zip(a, b))


def _normalize_label(label: str) -> str:
    """规范化 region label 到 contract 词表。

    关键: 保留标题层级(doc_title/section_heading/paragraph_heading)与边界角色
    (header/footer/page_number),不再把它们一律坍缩成 title/text。下游据此建正确
    的文档树并隔离页眉页脚样板,避免非连续内容污染正文 chunk。
    document-agnostic: 仅按版面模型 label 归一化,不含任何具体文本规则。
    """
    label = (label or "").strip().lower()
    mapping = {
        # ---- 正文 ----
        "text": "text",
        "abstract": "text",
        "reference_content": "text",
        "figure_title": "text",
        "table_title": "text",
        "formula_number": "text",
        "algorithm": "text",
        "vision_footnote": "text",
        # ---- 标题(保留层级) ----
        "doc_title": "doc_title",
        "title": "section_heading",
        "section_header": "section_heading",
        "section_heading": "section_heading",
        "paragraph_title": "paragraph_heading",
        "paragraph_heading": "paragraph_heading",
        # ---- 边界/样板(保留角色) ----
        "header": "header",
        "footer": "footer",
        "footer_image": "footer",
        "number": "page_number",
        "page_number": "page_number",
        # ---- 结构块 ----
        "table": "table",
        "figure": "figure",
        "image": "figure",
        "chart": "figure",
        "seal": "figure",
        "formula": "formula",
        "equation": "formula",
        "equation_isolated": "formula",
        "equation_inline": "formula",
        "inline_formula": "formula",
    }
    return mapping.get(label, "text")


def _normalize_bbox(coord):
    """归一化 bbox 到 [x1, y1, x2, y2] 格式。"""
    if coord is None:
        return None
    if isinstance(coord, list) and len(coord) == 4:
        return [float(v) for v in coord]
    if isinstance(coord, dict):
        for k in ("coordinate", "bbox", "box"):
            v = coord.get(k)
            if isinstance(v, list) and len(v) == 4:
                return [float(x) for x in v]
    return None


def _crop_region(page_img, bbox, crop_dir, region_id, label, page_dir, doc_out):
    """从页图裁切区域并返回相对路径。"""
    if page_img is None or bbox is None:
        return None

    label_norm = _normalize_label(label)

    if label_norm in ("figure", "image"):
        existing = _find_existing_crop(page_dir, bbox)
        if existing:
            return str(existing.relative_to(doc_out))

    try:
        x1, y1, x2, y2 = [int(v) for v in bbox]
        x1, y1 = max(0, x1), max(0, y1)
        x2, y2 = min(page_img.width, x2), min(page_img.height, y2)
        if x2 <= x1 or y2 <= y1:
            return None
        cropped = page_img.crop((x1, y1, x2, y2))
        out_path = crop_dir / f"{region_id}.png"
        cropped.save(str(out_path))
        return str(out_path.relative_to(doc_out))
    except Exception:
        return None


def _find_existing_crop(page_dir, bbox):
    """在 imgs/ 目录中查找已存在的裁切图(box 文件名匹配)。"""
    imgs_dir = page_dir / "imgs"
    if not imgs_dir.exists() or bbox is None:
        return None
    try:
        coords = [int(v) for v in bbox]
    except (ValueError, TypeError):
        return None
    pattern = f"box_{coords[0]}_{coords[1]}_{coords[2]}_{coords[3]}"
    for img in imgs_dir.iterdir():
        if img.is_file() and pattern in img.name:
            return img
    return None


def _save_recognized(recognized_dir, region_id, rec_text, rec_html, rec_latex):
    """落盘每区域识别文本。"""
    if rec_text:
        (recognized_dir / f"{region_id}.txt").write_text(
            str(rec_text), encoding="utf-8"
        )
    if rec_html:
        (recognized_dir / f"{region_id}.html").write_text(
            str(rec_html), encoding="utf-8"
        )
    if rec_latex:
        (recognized_dir / f"{region_id}.tex").write_text(
            str(rec_latex), encoding="utf-8"
        )


def _write_doc_ledger(doc_out: Path, pages):
    """写全文档 ledger.json。"""
    ledger_path = doc_out / "ledger.json"
    total_detected = sum(p["ledger"]["detected"] for p in pages)
    total_recognized = sum(p["ledger"]["recognized"] for p in pages)
    total_ignored = sum(len(p["ledger"].get("ignored", [])) for p in pages)
    all_dropped = []
    all_ignored = []
    for p in pages:
        all_dropped.extend(p["ledger"].get("dropped", []))
        all_ignored.extend(p["ledger"].get("ignored", []))
    total_dropped = len(all_dropped)
    total_recovered = sum(p["ledger"].get("recovered", 0) for p in pages)

    status = (
        "OK"
        if total_detected == total_recognized + total_dropped + total_ignored
        else "SILENT_LOSS"
    )

    coverage_ratios = [p["ledger"].get("coverageRatio", 0.0) for p in pages]
    avg_coverage = round(sum(coverage_ratios) / max(len(coverage_ratios), 1), 4)
    has_gap = any(p["ledger"].get("coverageStatus") == "COVERAGE_GAP" for p in pages)
    doc_coverage_status = "COVERAGE_GAP" if has_gap else "OK"

    ledger_path.write_text(
        json.dumps(
            {
                "detected": total_detected,
                "recognized": total_recognized,
                "dropped": all_dropped,
                "droppedCount": total_dropped,
                "ignored": all_ignored,
                "ignoredCount": total_ignored,
                "status": status,
                "coverageRatio": avg_coverage,
                "coverageStatus": doc_coverage_status,
                "recovered": total_recovered,
            },
            ensure_ascii=False,
            indent=2,
        ),
        encoding="utf-8",
    )


if __name__ == "__main__":
    port = int(os.environ.get("OCR_PIPELINE_PORT", "8128"))
    uvicorn.run(app, host="127.0.0.1", port=port)
