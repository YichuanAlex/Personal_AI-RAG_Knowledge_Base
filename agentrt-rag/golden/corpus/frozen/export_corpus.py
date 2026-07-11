import json, hashlib, subprocess, sys, os, re
from datetime import datetime, timezone

FROZEN = "/Users/yyy/Work/ws/ihs_agtjava/agentrt-rag/golden/corpus/frozen"
CORPUS = "/Users/yyy/Work/ws/ihs_agtjava/agentrt-rag/golden/corpus"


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
    rows = []
    for line in out.split("\n"):
        line = line.strip()
        if line:
            rows.append(json.loads(line))
    return rows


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


def sha256(s):
    return hashlib.sha256(s.encode("utf-8")).hexdigest()


def normalize_title(t):
    t = t.lower().strip()
    t = re.sub(r"[^\w\s]", "", t)
    t = re.sub(r"\s+", " ", t).strip()
    return t


# ── Step 1: Chunk snapshot ──
print("=== Step 1: Export chunk snapshot ===")
chunks = run_psql_json("""
SELECT row_to_json(t) FROM (
  SELECT doc_id, id AS "chunkId", seq,
         content_hash AS "contentHash", token_count AS "tokenCount",
         heading_path AS "headingPath", page_no AS "pageNo",
         parent_id AS "parentId", chunk_level AS "chunkLevel"
  FROM agentrt_knowledge_chunk
  WHERE status='active' ORDER BY doc_id, seq
) t
""")

recomputed_hash_count = 0
for c in chunks:
    if not c.get("contentHash") or c["contentHash"] == "":
        cid = c["chunkId"]
        content = run_psql_scalar(
            f"SELECT content FROM agentrt_knowledge_chunk WHERE id='{cid}'"
        )
        c["contentHash"] = sha256(content)
        recomputed_hash_count += 1

snapshot_path = f"{FROZEN}/corpus-snapshot-v1.jsonl"
with open(snapshot_path, "w", encoding="utf-8") as f:
    for c in chunks:
        f.write(json.dumps(c, ensure_ascii=False) + "\n")
print(f"  Wrote {len(chunks)} chunks (recomputed {recomputed_hash_count} hashes)")

# ── Step 2: Doc index ──
print("=== Step 2: Export doc index ===")
docs_raw = run_psql_json("""
SELECT row_to_json(t) FROM (
  SELECT doc_id, title, collection, content_hash AS "docHash"
  FROM agentrt_knowledge_doc ORDER BY doc_id
) t
""")

docs = []
for d in docs_raw:
    did = d["doc_id"]
    dh = d.get("docHash")
    if not dh or dh == "":
        dh = sha256(did)
    ac = run_psql_scalar(
        f"SELECT count(*) FROM agentrt_knowledge_chunk c WHERE c.doc_id='{did}' AND c.status='active'"
    )
    docs.append(
        {
            "doc_id": did,
            "title": d["title"],
            "collection": d["collection"],
            "docHash": dh,
            "activeChunks": int(ac or "0"),
        }
    )

# dedup grouping
for d in docs:
    d["_normTitle"] = normalize_title(d["title"])

dup_groups = []
used = set()
for i, d in enumerate(docs):
    if i in used:
        continue
    group = [i]
    used.add(i)
    for j in range(i + 1, len(docs)):
        if j in used:
            continue
        if (
            d["docHash"] == docs[j]["docHash"]
            or d["_normTitle"] == docs[j]["_normTitle"]
        ):
            group.append(j)
            used.add(j)
    dup_groups.append(group)

dup_group_count = 0
for group in dup_groups:
    if len(group) > 1:
        dup_group_count += 1
        best = max(group, key=lambda x: (docs[x]["activeChunks"], docs[x]["doc_id"]))
        gid = f"dupGroup_{dup_group_count}"
        for idx in group:
            docs[idx]["dupGroup"] = gid
            docs[idx]["canonical"] = idx == best
            if idx != best:
                docs[idx]["canonicalDocId"] = docs[best]["doc_id"]
    else:
        idx = group[0]
        docs[idx]["dupGroup"] = None
        docs[idx]["canonical"] = True

doc_index_path = f"{FROZEN}/corpus-doc-index-v1.jsonl"
with open(doc_index_path, "w", encoding="utf-8") as f:
    for d in docs:
        entry = {k: v for k, v in d.items() if not k.startswith("_")}
        f.write(json.dumps(entry, ensure_ascii=False) + "\n")
print(f"  Wrote {len(docs)} docs, {dup_group_count} dup groups")

# ── Step 3: CORPUS_VERSION.json ──
print("=== Step 3: Generate CORPUS_VERSION ===")
sorted_chunks = sorted(chunks, key=lambda x: x["chunkId"])
hash_chain = "".join(c["contentHash"] for c in sorted_chunks)
corpus_version = sha256(hash_chain)

version = {
    "corpusVersion": corpus_version,
    "docCount": len(docs),
    "activeChunkCount": len(chunks),
    "pgSource": "localhost:5435/agentrt",
    "generatedAt": datetime.now(timezone.utc).isoformat(),
    "dupGroupCount": dup_group_count,
    "recomputedHashCount": recomputed_hash_count,
    "note": "immutable; benchmarks MUST reference corpusVersion; manifest(64) deprecated stale",
}
with open(f"{FROZEN}/CORPUS_VERSION.json", "w", encoding="utf-8") as f:
    json.dump(version, f, indent=2, ensure_ascii=False)
    f.write("\n")
print(f"  corpusVersion: {corpus_version}")

# ── Step 4: Reconcile report ──
print("=== Step 4: Reconcile report ===")
manifest_path = f"{CORPUS}/corpus-manifest.jsonl"
manifest_doc_ids = set()
if os.path.exists(manifest_path):
    with open(manifest_path, "r") as f:
        for line in f:
            line = line.strip()
            if line:
                try:
                    entry = json.loads(line)
                    if "doc_id" in entry:
                        manifest_doc_ids.add(entry["doc_id"])
                except json.JSONDecodeError:
                    pass

pg_doc_ids = set(d["doc_id"] for d in docs)
both = pg_doc_ids & manifest_doc_ids
pg_only = pg_doc_ids - manifest_doc_ids
manifest_only = manifest_doc_ids - pg_doc_ids

reconcile = {
    "verdict": "MANIFEST_STALE" if manifest_only or pg_only else "OK",
    "pgOnly": sorted(list(pg_only)),
    "manifestOnly": sorted(list(manifest_only)),
    "both": sorted(list(both)),
}
with open(f"{FROZEN}/reconcile-report.json", "w", encoding="utf-8") as f:
    json.dump(reconcile, f, indent=2, ensure_ascii=False)
    f.write("\n")
print(f"  Verdict: {reconcile['verdict']}")

# ── Step 5: Deprecate old manifest ──
deprecated = f"{CORPUS}/corpus-manifest.jsonl.DEPRECATED"
if os.path.exists(manifest_path):
    os.rename(manifest_path, deprecated)
    print(f"  corpus-manifest.jsonl -> .DEPRECATED")

# ── Self-verify ──
print("\n=== Self-Verify ===")
errors = []

if len(chunks) != 1692:
    errors.append(f"snapshot {len(chunks)} != 1692")
if len(docs) != 84:
    errors.append(f"doc-index {len(docs)} != 84")

v2 = sha256("".join(c["contentHash"] for c in sorted_chunks))
if corpus_version != v2:
    errors.append(f"corpusVersion unstable: {corpus_version} vs {v2}")

canonical_counts = {}
for d in docs:
    g = d.get("dupGroup")
    if g:
        canonical_counts[g] = canonical_counts.get(g, 0) + (1 if d["canonical"] else 0)
for g, count in canonical_counts.items():
    if count != 1:
        errors.append(f"dupGroup {g}: {count} canonical (expected 1)")

snapshot_doc_ids = set(c["doc_id"] for c in chunks)
golden_ids = sorted(list(snapshot_doc_ids))[:12]
missing = [g for g in golden_ids if g not in pg_doc_ids]
if missing:
    errors.append(f"golden docIds missing from doc-index: {missing}")

for fname in [
    "corpus-snapshot-v1.jsonl",
    "corpus-doc-index-v1.jsonl",
    "CORPUS_VERSION.json",
    "reconcile-report.json",
]:
    fpath = f"{FROZEN}/{fname}"
    os.chmod(fpath, 0o444)

if errors:
    print(f"  FAILED ({len(errors)}):")
    for e in errors:
        print(f"    - {e}")
    sys.exit(1)
else:
    print("  ALL PASSED")
    print(f"  snapshot={len(chunks)} doc-index={len(docs)} version={corpus_version}")
    print(f"  dupGroups={dup_group_count} recomputed={recomputed_hash_count}")
    print(f"  files chmod 444, immutable.")
