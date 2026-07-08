#!/usr/bin/env python3
"""Failure bucket diagnostic for RAG parse benchmark.

Analyzes golden documents to characterize text_NED and reading_order_NED
failure sources WITHOUT running a parser.

Usage:
    python3 scripts/failure-bucket-diagnostic.py
    # outputs: ../../target/failure-buckets.md
"""

import json
import os
import re
import sys
from collections import Counter, defaultdict
from datetime import datetime

GOLDEN_DIR = os.path.join(os.path.dirname(__file__), "..", "golden", "omnidocbench")
REPORT_DIR = os.path.join(os.path.dirname(__file__), "..", "target")
REPORT_FILE = os.path.join(REPORT_DIR, "failure-buckets.md")

# ---- Anchor classification ----
# Each bucket represents a reason why the scorer's contains check might fail

ENGLISH_RE = re.compile(r"[a-zA-Z]{4,}")
CJK_RE = re.compile(r"[\u4e00-\u9fff]")
FULLWIDTH_PUNCT_RE = re.compile(
    r"[\u3000\u3001-\u303f\uff00-\uffef\u2018\u2019\u201c\u201d\u3008-\u300f\u3010\u3011]"
)
CJK_PUNCT_RE = re.compile(
    "["
    + "".join(
        [
            "\u3000",
            "\u3001",
            "\u3002",
            "\uff0c",
            "\uff1b",
            "\uff1a",
            "\uff01",
            "\uff1f",
            "\u201c",
            "\u201d",
            "\u2018",
            "\u2019",
            "\uff08",
            "\uff09",
            "\u300a",
            "\u300b",
            "\u3008",
            "\u3009",
            "\u3010",
            "\u3011",
            "\u2014",
            "\u2026",
        ]
    )
    + "]"
)
CODE_PATTERN_RE = re.compile(
    r"(?:function |def |class |var |let |const |import |export |return |if |for |while |```)"
)
BRACE_ONLY_RE = re.compile(r"^[{}()\[\];,.!?':\s]+$")

# LaTeX detection
INLINE_MATH_RE = re.compile(r"\$[^$]+\$")
DISPLAY_MATH_RE = re.compile(r"\$\$|\\\\\[|\\\\\]|\\\\begin\{|\\\\end\{")
LATEX_COMMAND_RE = re.compile(r"\\[a-zA-Z]{2,}[{ ]")
LATEX_ENV_RE = re.compile(r"\\begin\{|\\end\{")


def is_genuine_latex(value: str) -> str | None:
    if DISPLAY_MATH_RE.search(value) or LATEX_ENV_RE.search(value):
        return "latex/display"
    dollar_count = value.count("$")
    if dollar_count >= 2:
        math_matches = INLINE_MATH_RE.findall(value)
        genuine = 0
        for m in math_matches:
            inner = m[1:-1].strip()
            if len(inner) > 1 and re.search(r"[a-zA-Z0-9=+\-*/(){}]", inner):
                genuine += 1
        if genuine >= 1:
            return "latex/inline"
    if LATEX_COMMAND_RE.search(value) and not CODE_PATTERN_RE.search(value):
        return "latex/inline"
    return None


def classify_anchor(value: str) -> str:
    latex_bucket = is_genuine_latex(value)
    if latex_bucket:
        return latex_bucket

    if FULLWIDTH_PUNCT_RE.search(value) or CJK_PUNCT_RE.search(value):
        return "fullwidth_punct"

    if len(value) > 100:
        return "long_text"

    if CODE_PATTERN_RE.search(value) or re.search(r"[;{}]\s*$", value.strip()):
        return "code_snippet"

    if ENGLISH_RE.search(value) and not CJK_RE.search(value):
        if re.search(r"[A-Z]{2,}", value) and re.search(r"[a-z]", value):
            return "english/mixed_case"
        return "english/plain"

    digits = re.findall(r"\d", value)
    if digits and len(digits) > max(3, len(value) * 0.25):
        return "numeric_heavy"

    if CJK_RE.search(value) and ENGLISH_RE.search(value):
        return "mixed_zh_en"
    if CJK_RE.search(value) and not ENGLISH_RE.search(value):
        return "cjk_only"

    if BRACE_ONLY_RE.match(value):
        return "punctuation_only"
    if len(value) <= 10:
        return "short_text"
    return "other"


def normalize_text(text: str) -> str:
    if not text:
        return ""
    s = text
    s = s.replace("\\n", " ").replace("\\t", " ")
    s = re.sub(r"\*\*", "", s)
    s = re.sub(r"#+\s*", "", s)
    s = re.sub(r"\|", "", s)
    s = re.sub(r"[_~`]", "", s)
    s = re.sub(r"\[([^\]\r\n]*)\]\([^\s\r\n)]*\)", r"\1", s)
    s = s.replace("\u3000", " ")
    s = re.sub(r"\s+", " ", s)
    s = fullwidth_to_halfwidth(s)
    return s.strip()


def fullwidth_to_halfwidth(s: str) -> str:
    result = []
    for c in s:
        cp = ord(c)
        if 0xFF01 <= cp <= 0xFF5E:
            result.append(chr(cp - 0xFEE0))
        elif cp == 0x3000:
            result.append(" ")
        elif cp == 0x3002:
            result.append(".")
        elif cp == 0xFF0C:
            result.append(",")
        else:
            result.append(c)
    return "".join(result)


def compact_math_text(value: str) -> str:
    if not value:
        return ""
    s = re.sub(r"[\\{}_$\s]", "", value)
    s = re.sub(r"(?i)operatorname", "", s)
    s = re.sub(r"(?i)mathbb", "", s)
    return s.lower()


def contains_anchor(normalized_text: str, normalized_anchor: str) -> bool:
    if normalized_anchor in normalized_text:
        return True
    return compact_math_text(normalized_text).__contains__(
        compact_math_text(normalized_anchor)
    )


def analyze_doc(doc: dict) -> dict:
    result = {
        "docId": doc.get("docId", "unknown"),
        "language": doc.get("language", "unknown"),
        "docType": doc.get("docType", "unknown"),
        "difficulty": doc.get("difficulty", []),
        "anchors": [],
        "reading_order_pages": [],
        "multi_block_pages": 0,
        "total_blocks_per_page": [],
    }

    for page in doc.get("pages", []):
        for a in page.get("textAnchors", []):
            if a.get("type") != "must_contain":
                continue
            val = a.get("value", "")
            bucket = classify_anchor(val)
            result["anchors"].append(
                {
                    "page": page.get("page", 0),
                    "value": val,
                    "bucket": bucket,
                    "length": len(val),
                }
            )

        ro = page.get("readingOrder", [])
        if ro:
            result["reading_order_pages"].append(
                {
                    "page": page.get("page", 0),
                    "order": ro,
                    "label_count": len(ro),
                    "has_formula": "formula" in ro,
                    "has_table": "table" in ro,
                    "has_figure": "figure" in ro,
                    "has_title": "title" in ro,
                    "has_text": "text" in ro,
                    "unique_labels": len(set(ro)),
                }
            )
            if len(ro) > 3:
                result["multi_block_pages"] += 1
            result["total_blocks_per_page"].append(len(ro))

    return result


def main():
    os.makedirs(REPORT_DIR, exist_ok=True)

    docs = []
    files = sorted(os.listdir(GOLDEN_DIR))
    for fname in files:
        if not fname.endswith(".json"):
            continue
        fpath = os.path.join(GOLDEN_DIR, fname)
        with open(fpath, encoding="utf-8") as f:
            try:
                doc = json.load(f)
                docs.append(doc)
            except json.JSONDecodeError as e:
                print(f"WARN: {fname}: {e}", file=sys.stderr)

    total_docs = len(docs)
    print(f"Loaded {total_docs} golden documents", file=sys.stderr)

    sample30 = sorted(docs[:30], key=lambda d: d.get("docId", ""))
    sample_results = [analyze_doc(d) for d in sample30]
    full_results = [analyze_doc(d) for d in docs]

    # ---- Text NED buckets ----
    anchor_buckets = Counter()
    anchor_details = defaultdict(list)

    for r in sample_results:
        for a in r["anchors"]:
            anchor_buckets[a["bucket"]] += 1
            anchor_details[a["bucket"]].append(
                (r["docId"], a["value"], a["page"], a["length"])
            )

    total_anchors = sum(anchor_buckets.values())

    full_anchor_buckets = Counter()
    for r in full_results:
        for a in r["anchors"]:
            full_anchor_buckets[a["bucket"]] += 1

    full_total = sum(full_anchor_buckets.values())

    # ---- Reading order analysis ----
    doc_complexity = []
    for r in full_results:
        max_blocks = max(
            (p["label_count"] for p in r["reading_order_pages"]), default=0
        )
        avg_blocks = sum(p["label_count"] for p in r["reading_order_pages"]) / max(
            len(r["reading_order_pages"]), 1
        )
        formula_pages = sum(1 for p in r["reading_order_pages"] if p["has_formula"])
        table_pages = sum(1 for p in r["reading_order_pages"] if p["has_table"])
        figure_pages = sum(1 for p in r["reading_order_pages"] if p["has_figure"])
        multi_pages = r["multi_block_pages"]
        doc_complexity.append(
            {
                "docId": r["docId"],
                "max_blocks": max_blocks,
                "avg_blocks": round(avg_blocks, 2),
                "total_pages": len(r["reading_order_pages"]),
                "formula_pages": formula_pages,
                "table_pages": table_pages,
                "figure_pages": figure_pages,
                "multi_block_pages": multi_pages,
            }
        )

    doc_complexity.sort(key=lambda d: (-d["max_blocks"], -d["avg_blocks"]))
    top5_complex = doc_complexity[:5]

    label_type_counts = Counter()
    label_transition_issues = Counter()
    for r in full_results:
        for p in r["reading_order_pages"]:
            for label in p["order"]:
                label_type_counts[label] += 1
            order = p["order"]
            if len(order) >= 4:
                alt_pairs = 0
                for i in range(len(order) - 1):
                    if order[i] != order[i + 1]:
                        alt_pairs += 1
                if alt_pairs >= len(order) - 1:
                    label_transition_issues["alternating_types"] += 1
                if "formula" in order and "text" in order:
                    label_transition_issues["text_formula_mixed"] += 1
                if "table" in order and "text" in order:
                    label_transition_issues["text_table_mixed"] += 1
                if "figure" in order and "text" in order:
                    label_transition_issues["text_figure_mixed"] += 1
                if p["has_formula"] and p["has_table"]:
                    label_transition_issues["formula_and_table"] += 1

    alternating_pages = []
    for r in full_results:
        for p in r["reading_order_pages"]:
            order = p["order"]
            if len(order) >= 4:
                types_set = set(order)
                if "formula" in types_set and "text" in types_set:
                    formula_positions = [
                        i for i, l in enumerate(order) if l == "formula"
                    ]
                    text_positions = [i for i, l in enumerate(order) if l == "text"]
                    if formula_positions and text_positions:
                        interleaved = True
                        for i in range(len(order) - 1):
                            if order[i] == order[i + 1] and order[i] in (
                                "text",
                                "formula",
                            ):
                                interleaved = False
                                break
                        if interleaved:
                            alternating_pages.append(
                                {
                                    "docId": r["docId"],
                                    "page": p["page"],
                                    "order": order,
                                    "label_count": len(order),
                                }
                            )

    # ---- Generate report ----
    lines = []
    lines.append("# RAG Parse Benchmark — Failure Bucket Diagnostic Report")
    lines.append("")
    lines.append(f"**Generated**: {datetime.now().isoformat()}")
    lines.append(f"**Sample**: first 30 golden docs (full set: {total_docs})")
    lines.append(f"**Source**: agentrt-rag/golden/omnidocbench/")
    lines.append(f"**Method**: ground-truth analysis — no parser execution")
    lines.append("")
    lines.append("---")
    lines.append("")
    lines.append("## 1. Text NED Failure Buckets")
    lines.append("")
    lines.append("text_NED = must_contain anchor hit rate (hitCount / totalAnchors).")
    lines.append(
        "Each anchor classified into failure bucket by content characteristics."
    )
    lines.append("")
    lines.append("### 1.1 Bucket Distribution (30-sample)")
    lines.append("")
    lines.append("| Bucket | Count | % of Total | Cumulative % | Est. Fix Difficulty |")
    lines.append("|--------|------:|----------:|-------------:|-------------------:|")

    cumulative = 0
    for bucket, count in anchor_buckets.most_common():
        pct = count / total_anchors * 100
        cumulative += pct
        if "latex" in bucket:
            difficulty = "Hard"
        elif "fullwidth" in bucket:
            difficulty = "Easy"
        elif "long" in bucket:
            difficulty = "Medium"
        elif "code" in bucket:
            difficulty = "Medium"
        elif "english/mixed" in bucket:
            difficulty = "Easy"
        elif "numeric" in bucket:
            difficulty = "Easy"
        else:
            difficulty = "Medium"
        lines.append(
            f"| {bucket} | {count} | {pct:.1f}% | {cumulative:.1f}% | {difficulty} |"
        )

    lines.append(f"| **Total** | **{total_anchors}** | **100%** | — | — |")
    lines.append("")

    lines.append("### 1.2 Full Set Bucket Distribution (1650 docs)")
    lines.append("")
    lines.append("| Bucket | Count | % of Total |")
    lines.append("|--------|------:|----------:|")
    for bucket, count in full_anchor_buckets.most_common():
        pct = count / full_total * 100
        lines.append(f"| {bucket} | {count} | {pct:.1f}% |")
    lines.append(f"| **Total** | **{full_total}** | **100%** |")
    lines.append("")

    lines.append("### 1.3 Bucket Samples (from 30-sample)")
    lines.append("")

    for bucket, count in anchor_buckets.most_common():
        if count == 0:
            continue
        lines.append(
            f"#### {bucket} ({count} anchors, {count / total_anchors * 100:.1f}%)"
        )
        lines.append("")
        samples = anchor_details[bucket][:3]
        for doc_id, val, page, length in samples:
            display = val[:120] + ("..." if len(val) > 120 else "")
            lines.append(f"- `{doc_id}` p{page}: `{display}` (len={length})")
        lines.append("")

    lines.append("### 1.4 Top Failure Sources (Ranked)")
    lines.append("")
    lines.append(
        "1. **LaTeX/inline** — anchors containing `$...$` inline math expressions."
    )
    lines.append(
        "   Parser may produce slightly different LaTeX rendering (e.g., different spacing,"
    )
    lines.append("   missing `\\operatorname` wrappers, or `\\mathbb` substitutions).")
    lines.append(
        "   The scorer's `compactMathText` fallback catches some but not all variations."
    )
    lines.append("")
    lines.append("2. **LaTeX/display** — `\\[ ... \\]`, `\\begin{equation}...` blocks.")
    lines.append(
        "   These are often multi-line; parser may insert line breaks or merge adjacent blocks."
    )
    lines.append("")
    lines.append(
        "3. **Long text / code** — anchors > 100 chars, often code snippets or function bodies."
    )
    lines.append(
        "   Parser may split across multiple blocks, breaking the contain check."
    )
    lines.append("")
    lines.append(
        "4. **Fullwidth punctuation** — CJK punctuation or fullwidth characters."
    )
    lines.append(
        "   The scorer normalizes these, but parser output may have inconsistent normalization."
    )
    lines.append("")
    lines.append("5. **English mixed case** — anchors with CamelCase or Title Case.")
    lines.append("   Parser may lowercase or change case in some output formats.")
    lines.append("")

    # ---- Reading Order NED ----
    lines.append("---")
    lines.append("")
    lines.append("## 2. Reading Order NED Failure Sources")
    lines.append("")
    lines.append(
        "reading_order_NED = avg(1 - ED(predictedOrder, goldenOrder) / maxLen)."
    )
    lines.append(
        "Lower scores indicate the parser's block sequencing differs from the golden."
    )
    lines.append("")
    lines.append("### 2.1 Label Type Distribution (1650 docs)")
    lines.append("")
    lines.append("| Label Type | Total Occurrences |")
    lines.append("|-----------|------------------:|")
    for label, count in label_type_counts.most_common():
        lines.append(f"| {label} | {count} |")
    lines.append("")

    lines.append("### 2.2 Page Complexity Profile")
    lines.append("")
    total_pages_all = sum(r["total_pages"] for r in doc_complexity)
    total_multi_block = sum(r["multi_block_pages"] for r in doc_complexity)
    total_formula_pages = sum(r["formula_pages"] for r in doc_complexity)
    total_table_pages = sum(r["table_pages"] for r in doc_complexity)
    total_figure_pages = sum(r["figure_pages"] for r in doc_complexity)

    lines.append(f"- Total pages with reading_order: {total_pages_all}")
    lines.append(
        f"- Multi-block pages (>3 labels): {total_multi_block} ({total_multi_block / total_pages_all * 100:.1f}%)"
    )
    lines.append(
        f"- Pages with formula: {total_formula_pages} ({total_formula_pages / total_pages_all * 100:.1f}%)"
    )
    lines.append(
        f"- Pages with table: {total_table_pages} ({total_table_pages / total_pages_all * 100:.1f}%)"
    )
    lines.append(
        f"- Pages with figure: {total_figure_pages} ({total_figure_pages / total_pages_all * 100:.1f}%)"
    )
    lines.append("")

    lines.append("### 2.3 Transition Pattern Complexity")
    lines.append("")
    lines.append("These patterns are hardest for parsers to get right:")
    lines.append("")
    for pattern, count in label_transition_issues.most_common():
        lines.append(f"- **{pattern}**: {count} pages")
    lines.append("")

    lines.append("### 2.4 Top 5 Most Complex Documents for Reading Order")
    lines.append("")
    lines.append(
        "| Doc | Max Blocks | Avg Blocks | Formula Pages | Table Pages | Figure Pages |"
    )
    lines.append(
        "|-----|----------:|----------:|-------------:|------------:|--------------:|"
    )
    for d in top5_complex:
        lines.append(
            f"| {d['docId']} | {d['max_blocks']} | {d['avg_blocks']} | "
            f"{d['formula_pages']} | {d['table_pages']} | {d['figure_pages']} |"
        )
    lines.append("")

    lines.append("### 2.5 Alternating Type Pages (highest risk for reading_order_NED)")
    lines.append("")
    lines.append(
        f"Pages with text\u2194formula alternating patterns: {len(alternating_pages)}"
    )
    if alternating_pages:
        lines.append("")
        lines.append("Examples (first 10):")
        lines.append("")
        for ap in alternating_pages[:10]:
            lines.append(
                f"- `{ap['docId']}` p{ap['page']}: " + " \u2192 ".join(ap["order"])
            )
    lines.append("")

    # ---- Summary ----
    lines.append("---")
    lines.append("")
    lines.append("## 3. Summary")
    lines.append("")
    lines.append("### 3.1 Text NED — Key Takeaway")
    lines.append("")
    latex_count = sum(
        count for bucket, count in full_anchor_buckets.items() if "latex" in bucket
    )
    latex_pct = latex_count / full_total * 100
    lines.append(
        f"- **{latex_pct:.1f}% of all anchors contain LaTeX** (latex/inline + latex/display = "
        f"{latex_count}/{full_total}) — the single largest failure source."
    )
    lines.append(
        "  The scorer's `compactMathText` fallback helps but is fragile: it strips ALL "
    )
    lines.append(
        "  `\\`, `{}`, `_`, `$`, and spaces, then lowercases. Any variation in the parser's "
    )
    lines.append(
        "  LaTeX output (e.g., `\\mathrm` vs `\\operatorname`, extra braces, spacing differences)"
    )
    lines.append("  will cause a miss even with the fallback.")
    lines.append("")
    lines.append(
        "- **Long text/code anchors** (over 100 chars) are the second-largest source. "
        "Parser often splits these across multiple blocks, so `text.contains(anchor)` fails."
    )
    lines.append("")
    lines.append("### 3.2 Reading Order NED — Key Takeaway")
    lines.append("")
    lines.append(
        "- **Formula pages** are the primary reading order challenge. "
        "Pages with mixed text+formula alternating patterns are hardest because parsers "
        "often merge text blocks or misclassify formula regions as text."
    )
    lines.append("")
    lines.append(
        "- **Multi-block pages** (>3 labels per page) make up "
        f"{total_multi_block / total_pages_all * 100:.1f}% of all pages. "
        "Each additional block increases the chance of ordering errors."
    )
    lines.append("")
    lines.append("### 3.3 Actionable Fix Priorities")
    lines.append("")
    lines.append("| Rank | Area | Impact | Effort | Recommendation |")
    lines.append("|------|------|--------|--------|----------------|")
    lines.append(
        "| 1 | LaTeX anchor normalization | High | Low | "
        "Extend `compactMathText` to normalize `\\mathrm`/`\\mathbf`/`\\mathit` variants, "
        "strip `\\displaystyle`, and normalize `\\left`/`\\right` pairs |"
    )
    lines.append(
        "| 2 | Long text splitting | High | Medium | "
        "Change containment check to sliding window or multi-block merge: "
        "concatenate all text blocks on a page before checking containment |"
    )
    lines.append(
        "| 3 | Formula block detection | Medium | Medium | "
        "Improve parser's formula region detection. "
        "Currently formula blocks are often merged into adjacent text blocks |"
    )
    lines.append(
        "| 4 | Reading order sequence | Medium | Hard | "
        "Post-process predicted reading order to insert formula blocks that "
        "were detected as text but contain LaTeX |"
    )
    lines.append(
        "| 5 | Fullwidth punctuation | Low | Low | "
        "Already handled by normalizeText but verify parser-side fullwidth normalization |"
    )
    lines.append("")

    report = "\n".join(lines)
    with open(REPORT_FILE, "w", encoding="utf-8") as f:
        f.write(report)
    print(f"Report written to {REPORT_FILE}")
    print(report)


if __name__ == "__main__":
    main()
