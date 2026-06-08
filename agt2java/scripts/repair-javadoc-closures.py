#!/usr/bin/env python3
"""Repair Java files with unclosed /** comments introduced by comment stripping."""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "src"

OPEN = re.compile(r"^(\s*)/\*\*+\s*(.*)$")
CLOSE = re.compile(r"^\s*\*/\s*$")
TYPE = re.compile(r"^(\s*)(public |private |protected |@|class |interface |enum |record )")


def repair(text: str) -> str:
    lines = text.splitlines(keepends=True)
    out: list[str] = []
    i = 0
    while i < len(lines):
        line = lines[i]
        m = OPEN.match(line.rstrip("\n"))
        if not m:
            out.append(line)
            i += 1
            continue

        indent, rest = m.group(1), m.group(2).rstrip()
        # Single-line javadoc: /** ... */
        if rest.endswith("*/"):
            out.append(line)
            i += 1
            continue

        block = [line]
        i += 1
        closed = False
        while i < len(lines):
            nxt = lines[i]
            if CLOSE.match(nxt.rstrip("\n")):
                block.append(nxt)
                closed = True
                i += 1
                break
            # Another file-level javadoc starts before close — close previous
            if OPEN.match(nxt.rstrip("\n")) and TYPE.match(nxt.rstrip("\n")) is None:
                if not any(CLOSE.match(x.rstrip("\n")) for x in block):
                    block.append(f"{indent} */\n")
                out.extend(block)
                block = []
                closed = True
                break
            block.append(nxt)
            i += 1

        if not closed:
            # Insert closing before next declaration line
            if block and not block[-1].endswith("\n"):
                block[-1] += "\n"
            block.append(f"{indent} */\n")
        out.extend(block)

    return "".join(out)


def main() -> int:
    root = ROOT if len(sys.argv) < 2 else Path(sys.argv[1])
    fixed = 0
    for path in sorted(root.rglob("*.java")):
        original = path.read_text(encoding="utf-8")
        repaired = repair(original)
        if repaired != original:
            path.write_text(repaired, encoding="utf-8")
            fixed += 1
    print(f"Repaired {fixed} files")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
