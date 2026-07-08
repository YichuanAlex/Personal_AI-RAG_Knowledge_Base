# Golden Annotation Guideline v1.0

## Purpose

This guideline defines how to annotate the parser golden set for AgentRT RAG document parsing acceptance. It is the source of truth for `golden/<doc_id>.json` files and must be referenced by `guidelineVersion: "1.0"`.

The golden set measures parser output against human-reviewed anchors. It does not judge retrieval quality, answer quality, or medical correctness beyond extracted document structure and text.

## Roles

- `annotator`: creates first annotation from the source PDF.
- `reviewedBy`: independently checks schema, anchors, counts, and ambiguous cases.
- `adjudicator`: resolves double-annotation disagreements when Cohen's kappa is below threshold.

Every golden file must have one annotator and one reviewer. At least 20% of documents must be double-annotated before review for consistency measurement.

## Document Selection

Each first-phase golden set must contain at least 30 PDFs and cover these dimensions:

| Dimension | Required coverage |
|---|---|
| Layout | pure text, single column, multi-column, mixed text/image |
| Difficulty | complex table, formula or chemical expression, flowchart, scanned page, handwritten signature or seal |
| Source | digital PDF, scanned PDF, mixed PDF |
| Medical type | lab report, clinical guideline, drug instruction, medical record, medical paper |

One PDF may satisfy multiple dimensions. Do not fill the set with easy text-only PDFs.

## File Layout

```text
golden/
  GUIDELINE.md
  pdfs/
    <doc_id>.pdf
  <doc_id>.json
```

`doc_id` must be lowercase kebab-case and stable. Do not encode patient identifiers, hospital identifiers, or other sensitive data in file names.

## Golden JSON Contract

Each file must follow this shape:

```json
{
  "docId": "med-report-001",
  "sourcePath": "golden/pdfs/med-report-001.pdf",
  "docType": "lab_report",
  "difficulty": ["complex_table", "scanned"],
  "language": "zh",
  "pageCount": 3,
  "annotator": "annotator-a",
  "reviewedBy": "reviewer-b",
  "annotatedAt": "2026-07-08",
  "guidelineVersion": "1.0",
  "pages": [],
  "docLevel": {
    "hasTextLayer": false,
    "expectedOcr": true,
    "knownIssues": []
  }
}
```

Required fields must not be null. Use empty arrays only when there is truly nothing to annotate.

## Page Annotation

Each `pages[]` item must include:

```json
{
  "page": 1,
  "regions": { "title": 1, "text": 4, "table": 1, "figure": 0 },
  "readingOrder": ["title", "text", "text", "table", "text"],
  "textAnchors": [],
  "tables": [],
  "formulas": []
}
```

`page` is 1-based and must match visible PDF page order. Do not use zero-based page numbers.

## Region Types

Use only these region labels in v1.0:

| Label | Meaning |
|---|---|
| `title` | document title, section title, or major heading |
| `text` | paragraph, list, note, caption, or non-tabular prose |
| `table` | structured row/column content |
| `figure` | chart, image, flowchart, stamp, signature, diagram |
| `formula` | math formula, chemical expression, equation-like expression |

If a block mixes label types, choose the dominant semantic type. If a table has a caption, count the caption as `text` unless it is visually embedded as the table header.

## Tables

A table is content whose meaning depends on row/column alignment. This includes borderless tables, lab result grids, fee lists, dosage tables, and comparison matrices.

Rules:

- Cross-page table: annotate as one logical table if header and row sequence continue across pages; add the same `tableId` with page-specific notes.
- Nested table: annotate only the outer logical table unless inner structure is independently meaningful.
- Merged cells: `rows` and `cols` describe the logical grid after rowspan/colspan expansion.
- Rotated or vertical table: annotate as table if row/column relation is visible.
- Broken OCR table in prediction is not a golden concern; golden records the correct table.

Minimum table fields:

```json
{
  "tableId": "t1",
  "rows": 8,
  "cols": 4,
  "keyCells": [
    { "row": 2, "col": 2, "value": "6.5" },
    { "row": 3, "col": 3, "value": "偏高" }
  ]
}
```

Use 1-based `row` and `col`. `keyCells` must cover clinically or structurally important cells, not random cells. For complex tables, include normalized `html` for TEDS scoring.

## Text Anchors

Use text anchors to check objective parser behavior without full-text annotation.

Allowed types:

| Type | Meaning |
|---|---|
| `must_contain` | parser output should contain this visible content |
| `must_not_contain` | parser output should not contain this content |

Examples:

```json
{ "type": "must_contain", "value": "血常规检查报告", "page": 1 }
{ "type": "must_not_contain", "value": "第1页 共3页", "page": 1, "reason": "页脚不应进正文" }
```

Rules:

- Anchor text must be visible in source PDF or explicitly marked as excluded noise.
- Prefer exact medical terms, table headers, abnormal indicators, section headings, and key values.
- Avoid long paragraphs as anchors; use short deterministic spans.
- Do not use subjective anchors such as "looks correct" or "mostly readable".
- Page headers, footers, watermarks, scanning artifacts, and duplicated page numbers should be `must_not_contain` when they would pollute downstream chunks.

## Reading Order

`readingOrder` records human natural reading order as region labels. It is used for sequence-level NED.

Rules:

- Single column: top to bottom.
- Two columns: left column top to bottom, then right column top to bottom, unless visual cues clearly indicate another sequence.
- Title before body.
- Caption before figure or table only if it is read as an introduction; otherwise after.
- Header/footer/watermark excluded from reading order.
- Cross-page continuation starts on next page with the continued region label.

## Formulas And Chemical Expressions

Use `formula` for math equations, dosage formulas, units with expression structure, and chemical expressions that should not be flattened into ordinary prose.

Rules:

- Store formula content as LaTeX when possible.
- Preserve medical units and superscripts/subscripts when clinically relevant.
- Chemical expressions may use plain text if LaTeX would reduce readability.

## Scanned PDFs And OCR Expectation

Set document-level fields as follows:

- `hasTextLayer=false` when selectable embedded text is absent or unusable.
- `expectedOcr=true` when parser must use OCR to extract content.
- Never mark scanned pages as expected-empty only because text is not selectable.

## Exclusions

Do not annotate:

- Full document text unless needed for a focused NED sample.
- Subjective visual quality.
- Medical truth of extracted claims.
- Retrieval relevance or answer correctness.
- Patient identifiers beyond what already exists in sanitized fixture PDFs.

## Review Checklist

Reviewer must verify:

- `guidelineVersion` is `1.0`.
- `sourcePath` exists and matches `docId`.
- `pageCount` equals actual PDF page count.
- Every page number is 1-based and in range.
- Region counts match visible page layout.
- `readingOrder` length and labels are consistent with annotated regions.
- Every `must_contain` anchor is visible on the declared page.
- Every `must_not_contain` anchor has a reason.
- Table `rows`, `cols`, and `keyCells` are self-consistent.
- `keyCells` use 1-based coordinates and stay within table bounds.
- `docLevel.hasTextLayer` and `docLevel.expectedOcr` match the PDF.

## Consistency Gate

Before using the golden set for acceptance:

- Double-annotate at least 20% of PDFs.
- Compute Cohen's kappa for region counts and table row/column decisions.
- Required threshold: kappa >= 0.75.
- If kappa < 0.75, stop benchmark work, revise this guideline, then re-annotate disputed cases.

## Scoring Self-Check

After scoring engine implementation, run golden-as-prediction self-check. Feeding golden-derived perfect predictions into the scorer must produce near-perfect metrics:

| Metric | Expected |
|---|---:|
| `parse_success_rate` | 1.0 |
| `region_recall` | 1.0 |
| `page_metadata_coverage` | 1.0 |
| `text_NED` | 1.0 |
| `table_TEDS` | 1.0 when `html` exists |
| `table_TEDS_S` | 1.0 when `html` exists |
| `reading_order_NED` | 1.0 |
| `empty_indexed_chunk_count` | 0 |
| `rejected_block_indexed_count` | 0 |

If self-check fails, fix scorer or annotation normalization before judging any parser.

## OmniDocBench Local Assets

OmniDocBench converted golden files live in:

```text
agentrt-rag/golden/omnidocbench/
```

The already-downloaded full OmniDocBench fixture cache lives in:

```text
agentrt-rag/golden/omnidocbench-full/
  OmniDocBench.json
  tree.json
  assets/
```

Use this `assetDir` for real parser benchmarks:

```text
agentrt-rag/golden/omnidocbench-full/assets
```

Do not download OmniDocBench images again before checking this directory. The directory is local benchmark data and is intentionally ignored by Git.

For the 30-document PaddleOCR-VL benchmark, run from `agentrt-rag/`:

```bash
mvn -Dtest=OmniDocBenchParserBenchmarkTest \
  -Domnidocbench.goldenDir=/Users/yyy/Work/ws/ihs_agtjava/agentrt-rag/golden/omnidocbench \
  -Domnidocbench.assetDir=/Users/yyy/Work/ws/ihs_agtjava/agentrt-rag/golden/omnidocbench-full/assets \
  -Domnidocbench.limit=30 \
  -Dpaddleocrvl.timeoutSeconds=600 test
```
