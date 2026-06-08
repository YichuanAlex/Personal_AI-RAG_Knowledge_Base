#!/usr/bin/env python3
"""Remove TypeScript alignment annotations from Java comments only."""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "src"

TS_IN_TEXT = re.compile(
    r"("
    r"[（(]\s*对齐\s*TS[^）)]*[）)]|"
    r"[，,]?\s*对齐\s*TS[^。\n]*[。]?|"
    r"\s*[—–-]\s*对齐\s*TS[^。\n]*[。]?|"
    r"\s*[—–-]\s*mirrors\s+TS[^。\n]*[。\.]?|"
    r"\s*mirrors\s+TS[^。\n]*[。\.]?|"
    r"\s*[—–-]\s*对应\s+TS[^。\n]*[。]?|"
    r"\s*对应\s*TS[：:][^。\n]*|"
    r"\s*对应\s*TS\s+\w+[^。\n]*|"
    r"\s*[—–-]\s*与\s+TS[^。\n]*[。]?|"
    r"\s*与\s+TS[^。\n]*1:1[^。\n]*[。]?|"
    r"\s*镜像\s+TS[^。\n]*[。]?|"
    r"\s*aligning\s+with\s+TS[^.\n]*\.?|"
    r"\s*1:1\s*对齐[^。\n]*[。]?|"
    r"\s*结构\s*1:1\s*对齐[^。\n]*[。]?|"
    r"\s*Java\s*适配[：:]\s*结构化\s*1:1\s*对齐[^。\n]*[。]?|"
    r"\s*Java\s*版[：:]\s*结构\s*1:1\s*对齐[^。\n]*[。]?|"
    r"\s*此类为结构\s*1:1\s*对齐占位符[^。\n]*[。]?|"
    r"\s*但从\s+TS\s+apihub\s+角度[^。\n]*[。]?|"
    r"\s*NOTE:\s*对齐\s*TS[^。\n]*|"
    r"\s*对齐\s*TS\s+SDK[^。\n]*|"
    r"\s*PtySession[^。\n]*TS\s+apihub[^。\n]*|"
    r"\s*与\s+TS\s+版[^。\n]*|"
    r"\s*前端\s+SessionApi\.ts[^。\n]*|"
    r"[—–-]\s*mirrors\s+TS[^。\n]*|"
    r"\s*对应\s*TS[^\n]*|"
    r"\s*（对应\s*TS）|"
    r"\bTS Agent is a facade that exposes:\s*|"
    r"\s*this class provides 1:1 structural alignment\s*|"
    r"[—–-]\s*$"
    r")",
    re.IGNORECASE,
)

DROP_LINE = re.compile(
    r"^(?:"
    r"TS apihub"
    r"|.*TS apihub →"
    r"|.*TS apihub 覆盖矩阵"
    r"|=+\s*对齐 TS"
    r"|=+\s*TS apihub"
    r"|.*[═│┌┐├┤└┘┬┴].*TS"
    r"|-\s+.+\s*→"
    r"|.+\s→\s.*✅"
    r"|Action 层 API 全覆盖矩阵"
    r"|此文件作为 \"索引/总入口\""
    r"|TS 段"
    r"|缺少的操作"
    r"|每个 @Nested 类对应一个 TS apihub segment"
    r"|每个测试方法对应一个 TS apihub operationId"
    r")",
    re.IGNORECASE,
)

TRAILING = re.compile(r"[，,\s。\.]+$")


def strip_ts(text: str) -> str:
    text = TS_IN_TEXT.sub("", text)
    text = re.sub(r"^TS:\s*", "", text)
    text = re.sub(r"^TS [A-Za-z0-9_.]+[:\s]+", "", text)
    text = re.sub(r"^TS tests?\s+", "", text, flags=re.I)
    text = re.sub(r"^TS uses?\s+", "", text, flags=re.I)
    text = re.sub(r"^TS defines?\s+", "", text, flags=re.I)
    text = re.sub(r"TS-aligned\s*", "", text, flags=re.I)
    text = re.sub(r"aligned with TS:?\s*", "", text, flags=re.I)
    text = re.sub(r"TS 版行为：\s*", "", text)
    text = re.sub(r"TS 基线:?\s*", "", text)
    text = re.sub(r"来自 TS 基线\s*", "", text)
    text = re.sub(r"与 TS [^。\n]*对齐[^。\n]*", "", text)
    text = re.sub(r"until aligned with TS\b[^.\n]*", "", text, flags=re.I)
    text = re.sub(r"mirrors the TS\b[^.\n]*", "", text, flags=re.I)
    text = re.sub(r"\baligns with TS\b[^.\n]*\.?", "", text, flags=re.I)
    text = re.sub(r"\bmatching the TS\b[^.\n]*", "", text, flags=re.I)
    text = re.sub(r"\bmirroring TS\b[^.\n]*", "", text, flags=re.I)
    text = re.sub(r"\bTS-equivalent\b[^.\n]*", "", text, flags=re.I)
    text = re.sub(r"\bTS-specific\b[^.\n]*", "", text, flags=re.I)
    text = re.sub(r"\bIn TS,?\s+", "", text, flags=re.I)
    text = re.sub(r"\bunlike TS\b[^.\n]*", "", text, flags=re.I)
    text = re.sub(r"\bdiffers from TS\b[^.\n]*", "", text, flags=re.I)
    text = re.sub(r"\bTS baseline:\s*", "", text, flags=re.I)
    text = re.sub(r"\bverify interact __suspend pattern\b[^.\n]*", "verify interact __suspend pattern", text, flags=re.I)
    return TRAILING.sub("", text.strip())


def should_drop_line(text: str) -> bool:
    s = text.strip()
    if not s:
        return True
    if DROP_LINE.match(s):
        return True
    if re.search(r"[│├└┬┴═]", s) and re.search(r"TS|apihub|segment", s, re.I):
        return True
    if re.match(r"^[\s│├└┬┴─═+\-]+$", s):
        return True
    if "→" in s and "✅" in s:
        return True
    return False


def process_javadoc_block(lines: list[str]) -> list[str]:
    """lines include opening /** and closing */"""
    if len(lines) == 1:
        line = lines[0]
        inner = re.sub(r"^(\s*)/\*+\s*", r"\1", line)
        inner = re.sub(r"\s*\*/\s*$", "", inner)
        cleaned = strip_ts(inner)
        if not cleaned:
            return []
        indent = re.match(r"^(\s*)", line).group(1)
        return [f"{indent}/** {cleaned} */\n"]

    indent = re.match(r"^(\s*)\*", lines[1] if len(lines) > 1 else lines[0]).group(1)
    open_line = lines[0].rstrip("\n")
    open_m = re.match(r"^(\s*)/\*+\s*(.*)$", open_line)
    kept: list[str] = []
    if open_m:
        open_indent, open_body = open_m.group(1), open_m.group(2).strip()
        if open_body and not open_body.startswith("*"):
            cleaned_open = strip_ts(open_body)
            if cleaned_open:
                kept.append(f"{open_indent}/**\n{indent} * {cleaned_open}\n")
            else:
                kept.append(f"{open_indent}/**\n")
        else:
            kept.append(lines[0])
    else:
        kept.append(lines[0])

    for line in lines[1:-1]:
        m = re.match(r"^(\s*)\*(?:\s?(.*))?$", line.rstrip("\n"))
        if not m:
            kept.append(line)
            continue
        body = m.group(2) or ""
        if should_drop_line(body):
            continue
        cleaned = strip_ts(body)
        if not cleaned:
            continue
        kept.append(f"{indent} * {cleaned}\n")

    if len(kept) == 1:
        return []
    kept.append(lines[-1])
    return kept


def process_line_comment(prefix: str, body: str) -> str | None:
    if should_drop_line(body):
        return None
    cleaned = strip_ts(body)
    if not cleaned:
        return None
    return prefix + cleaned


def process_file(path: Path) -> bool:
    original = path.read_text(encoding="utf-8")
    lines = original.splitlines(keepends=True)
    out: list[str] = []
    i = 0
    while i < len(lines):
        line = lines[i]

        # Block javadoc
        if re.match(r"^\s*/\*\*", line):
            block = [line]
            i += 1
            if line.rstrip().endswith("*/") and not line.rstrip().endswith("**/"):
                out.extend(process_javadoc_block(block))
                continue
            while i < len(lines):
                block.append(lines[i])
                if lines[i].strip().endswith("*/"):
                    i += 1
                    break
                i += 1
            out.extend(process_javadoc_block(block))
            continue

        # Full-line // comment
        m = re.match(r"^(\s*//\s?)(.*)$", line.rstrip("\n"))
        if m:
            nl = "\n" if line.endswith("\n") else ""
            processed = process_line_comment(m.group(1), m.group(2))
            if processed is not None:
                out.append(processed + nl)
            i += 1
            continue

        # Trailing // comment on code line
        m = re.match(r"^(.*?)(\s+//\s?)(.+)$", line.rstrip("\n"))
        if m and not m.group(1).strip().startswith('"'):
            code, sep, comment = m.group(1), m.group(2), m.group(3)
            cleaned = strip_ts(comment)
            nl = "\n" if line.endswith("\n") else ""
            if cleaned and not should_drop_line(comment):
                out.append(code + sep + cleaned + nl)
            else:
                out.append(code.rstrip() + nl)
            i += 1
            continue

        out.append(line)
        i += 1

    text = re.sub(r"\n{3,}", "\n\n", "".join(out))
    if text != original:
        path.write_text(text, encoding="utf-8")
        return True
    return False


def main() -> int:
    root = ROOT if len(sys.argv) < 2 else Path(sys.argv[1])
    changed = sum(process_file(p) for p in sorted(root.rglob("*.java")))
    print(f"Updated {changed} files")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
