import json, subprocess, sys, os, re

FROZEN = "/Users/yyy/Work/ws/ihs_agtjava/agentrt-rag/golden/corpus/frozen"
OUT = "/Users/yyy/Work/ws/ihs_agtjava/agentrt-rag/golden/authoring-pack"


def run_psql_json(query):
    env = os.environ.copy()
    env["PGPASSWORD"] = "agserver123"
    proc = subprocess.run(
        [
            "psql",
            "-h",
            "localhost",
            "-p",
            "5435",
            "-U",
            "agserver",
            "-d",
            "agentrt",
            "-t",
            "-A",
            "-c",
            query,
        ],
        capture_output=True,
        text=True,
        env=env,
    )
    if proc.returncode != 0:
        print(f"PSQL ERROR: {proc.stderr}", file=sys.stderr)
        sys.exit(1)
    out = proc.stdout.strip()
    if not out:
        return []
    return [json.loads(line) for line in out.split("\n") if line.strip()]


def run_psql_scalar(query):
    env = os.environ.copy()
    env["PGPASSWORD"] = "agserver123"
    proc = subprocess.run(
        [
            "psql",
            "-h",
            "localhost",
            "-p",
            "5435",
            "-U",
            "agserver",
            "-d",
            "agentrt",
            "-t",
            "-A",
            "-c",
            query,
        ],
        capture_output=True,
        text=True,
        env=env,
    )
    return proc.stdout.strip()


# Load canonical docs from frozen-v2 doc index
canonical = []
with open(f"{FROZEN}/corpus-doc-index-v2.jsonl") as f:
    for line in f:
        d = json.loads(line)
        if d.get("canonical") is True:
            canonical.append(d)

print(f"Canonical docs: {len(canonical)}")

os.makedirs(OUT, exist_ok=True)

index_rows = []

for doc in canonical:
    did = doc["doc_id"]
    title = doc["title"]
    collection = doc["collection"]
    ac = doc["activeChunks"]

    sql = f"""
    SELECT row_to_json(t) FROM (
      SELECT id AS "chunkId", seq, heading_path AS "headingPath", page_no AS "pageNo",
             chunk_level AS "chunkLevel", parent_id AS "parentId", token_count AS "tokenCount",
             left(content,240) AS preview,
             (content ~ '\\|.*\\|') AS "likelyTable"
      FROM agentrt_knowledge_chunk WHERE doc_id='{did}' AND status='active' ORDER BY seq
    ) t
    """
    rows = run_psql_json(sql)

    # Write JSONL
    outpath = f"{OUT}/{did}.jsonl"
    with open(outpath, "w", encoding="utf-8") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")

    # Analyze for INDEX
    table_count = sum(1 for r in rows if r.get("likelyTable"))
    has_parent = any(r.get("parentId") for r in rows if r.get("parentId"))
    has_children = any(r.get("chunkLevel", 0) > 0 for r in rows)
    numeric_dense = sum(
        1 for r in rows if re.search(r"\d+[.,]\d+", r.get("preview", ""))
    )
    multi_level = (
        len(
            set(r.get("chunkLevel", 0) for r in rows if r.get("chunkLevel") is not None)
        )
        > 1
    )

    # Candidate type hints
    hints = []
    if table_count > 0:
        hints.append("TABLE_EVIDENCE")
    if has_parent or multi_level:
        hints.append("S2B_REQUIRED")
    if numeric_dense >= len(rows) * 0.3:
        hints.append("NUMERIC")
    if ac >= 15:
        hints.append("LONG_CTX")

    hint_str = ", ".join(hints) if hints else "BASIC"

    # Exclude doc with test marker
    exclude = (
        "titleQualityFlag" in doc
        and doc.get("titleQualityFlag") == "contains_test_marker"
    )

    index_rows.append(
        {
            "docId": did,
            "title": title,
            "collection": collection,
            "activeChunks": ac,
            "tableChunks": table_count,
            "hasHierarchy": has_parent or multi_level,
            "numericDense": numeric_dense,
            "candidateTypes": hint_str,
            "exclude": exclude,
        }
    )

print(f"Exported {len(index_rows)} canonical docs")

# Write INDEX.md
md_lines = [
    "# Authoring Pack Index\n",
    f"> Generated from frozen-v2 ({len(canonical)} canonical docs, {len(index_rows)} after exclusion)\n",
    "| # | docId | title | collection | chunks | tableChunks | hierarchy | numericDense | candidateTypes |",
    "|---|-------|-------|------------|--------|-------------|-----------|--------------|----------------|",
]

count = 0
for r in sorted(index_rows, key=lambda x: x["docId"]):
    if r["exclude"]:
        continue
    count += 1
    md_lines.append(
        f"| {count} "
        f"| `{r['docId']}` "
        f"| {r['title']} "
        f"| {r['collection']} "
        f"| {r['activeChunks']} "
        f"| {r['tableChunks']} "
        f"| {'Y' if r['hasHierarchy'] else 'N'} "
        f"| {r['numericDense']} "
        f"| {r['candidateTypes']} |"
    )

md_lines.append("")
md_lines.append("## Legend")
md_lines.append(
    "- **TABLE_EVIDENCE**: doc has table-rich chunks, good for table-based QA"
)
md_lines.append(
    "- **S2B_REQUIRED**: doc has parent/child hierarchy, good for section-to-block reasoning"
)
md_lines.append(
    "- **NUMERIC**: doc has numeric-dense previews, good for numerical reasoning"
)
md_lines.append(
    "- **LONG_CTX**: doc has >=15 active chunks, good for long-context retrieval"
)
md_lines.append("- **BASIC**: no strong signal, suitable for general QA")
md_lines.append("")

with open(f"{OUT}/INDEX.md", "w", encoding="utf-8") as f:
    f.write("\n".join(md_lines))

print(f"INDEX.md written ({count} docs listed, {len(canonical) - count} excluded)")
