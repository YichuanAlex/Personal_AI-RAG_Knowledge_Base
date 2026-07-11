#!/usr/bin/env python3
"""
validate_shard.py — T-VAL【Flash】通用 shard 校验器 (Wave 2)
=========================================================
输入任意 RetrievalGoldenCase shard JSONL，逐条校验并输出报告。

探明结论（chunk id 真实格式）
-----------------------------
PG 表 agentrt_knowledge_chunk DDL:
    id TEXT PRIMARY KEY  -- 形如 ui-<hex>#<seq>，例如 ui-af3456bb#1
证据 evidenceId (`ui-af3456bb#1`) 直接对应 id 列，无需拆分 doc_id 和 seq。
因此 PG 存在性检查:
    SELECT count(*) FROM agentrt_knowledge_chunk WHERE id = '<evidenceId>' AND status = 'active'

若 PG 不可用，回退到 frozen corpus-snapshot-v2.jsonl 的 chunkId 集合做存在性检查。

用法:
    python validate_shard.py [--shard PATH] [--skip-pg] [--pg-conn HOST:PORT/DB]
"""

import json
import re
import sys
import os
import argparse
from pathlib import Path

# ── 正则 ──
EVIDENCE_ID_RE = re.compile(r"^ui-[0-9a-f]+#\d+$")
DOC_ID_RE = re.compile(r"^ui-[0-9a-f]+$")

# ── 允许值（Wave 2 spec）──
ALLOWED_GRADES = frozenset(
    {
        "DIRECT_GOLD_EVIDENCE",
        "RELEVANT",
        "MARGINAL",
        "IRRELEVANT",
    }
)
ALLOWED_TAGS = frozenset(
    {
        "LEXICAL_EXACT",
        "TABLE_EVIDENCE",
        "OCR_SENSITIVE",
        "S2B_REQUIRED",
        "QUERY_TYPO",
    }
)
ALLOWED_SOURCE = "llm"
ALLOWED_REVIEW_STATUS = "DRAFT"
DISALLOWED_REVIEW_STATUSES = frozenset({"AUTO_VALIDATED", "HUMAN_REVIEWED"})

# ── 路径 ──
TOOLS_DIR = Path(__file__).resolve().parent
GOLDEN_DIR = TOOLS_DIR.parent
FROZEN_DIR = GOLDEN_DIR / "corpus" / "frozen"
DEFAULT_SHARD = GOLDEN_DIR / "retrieval" / "retrieval-golden.jsonl"
PROPOSAL_SHARD = GOLDEN_DIR / "retrieval" / "reanchored-golden.proposal.jsonl"


def load_jsonl(path):
    entries = []
    for i, line in enumerate(path.read_text(encoding="utf-8").strip().split("\n")):
        line = line.strip()
        if not line:
            continue
        try:
            entries.append(json.loads(line))
        except json.JSONDecodeError as e:
            entries.append({"_parse_error": str(e), "_line": i + 1})
    return entries


def load_doc_index():
    path = FROZEN_DIR / "corpus-doc-index-v2.jsonl"
    if not path.exists():
        return None, f"frozen doc-index not found: {path}"
    docs = {}
    for line in path.read_text(encoding="utf-8").strip().split("\n"):
        if not line:
            continue
        d = json.loads(line)
        docs[d["doc_id"]] = d
    return docs, None


def load_snapshot_chunk_ids():
    path = FROZEN_DIR / "corpus-snapshot-v2.jsonl"
    if not path.exists():
        return None, f"frozen snapshot not found: {path}"
    ids = set()
    for line in path.read_text(encoding="utf-8").strip().split("\n"):
        if not line:
            continue
        c = json.loads(line)
        ids.add(c["chunkId"])
    return ids, None


def check_pg_evidence(evidence_id, cursor):
    cursor.execute(
        "SELECT count(*) FROM agentrt_knowledge_chunk WHERE id = %s AND status = 'active'",
        (evidence_id,),
    )
    row = cursor.fetchone()
    return row[0] > 0


def collect_evidence_ids(case):
    ids = set()
    for qrel in case.get("qrels", []):
        eid = qrel.get("evidenceId")
        if eid:
            ids.add(eid)
    for heid in case.get("hardNegativeEvidenceIds", []):
        if heid:
            ids.add(heid)
    return ids


def validate_case(case, idx, doc_index, snapshot_chunk_ids, pg_cursor):
    fails = []
    qid = case.get("queryId", f"#line_{idx + 1}")

    # ── @1: schema 完整性 ──
    required_fields = [
        "queryId",
        "query",
        "queryType",
        "difficulty",
        "answerable",
        "expectedFact",
        "relevantDocumentIds",
        "qrels",
        "reviewStatus",
    ]
    for field in required_fields:
        if field not in case:
            fails.append(f'{qid}: missing required field "{field}"')

    if "_parse_error" in case:
        fails.append(f"{qid}: JSON parse error: {case['_parse_error']}")
        return fails

    # ── @2: 类型校验 ──
    if not isinstance(case.get("queryId"), str):
        fails.append(f"{qid}: queryId must be string")
    if not isinstance(case.get("query"), str):
        fails.append(f"{qid}: query must be string")
    if not isinstance(case.get("answerable"), bool):
        fails.append(f"{qid}: answerable must be boolean")
    if not isinstance(case.get("relevantDocumentIds"), list):
        fails.append(f"{qid}: relevantDocumentIds must be list")
    if not isinstance(case.get("qrels"), list):
        fails.append(f"{qid}: qrels must be list")
    if not isinstance(case.get("hardNegativeEvidenceIds", []), list):
        fails.append(f"{qid}: hardNegativeEvidenceIds must be list")

    # ── @3: evidenceId 正则 ──
    qrels = case.get("qrels", [])
    for qi, qrel in enumerate(qrels):
        eid = qrel.get("evidenceId", "")
        if not EVIDENCE_ID_RE.match(eid):
            fails.append(
                f'{qid}: qrels[{qi}].evidenceId "{eid}" does not match ^ui-[0-9a-f]+#\\d+$'
            )

    hard_neg = case.get("hardNegativeEvidenceIds", [])
    for hi, heid in enumerate(hard_neg):
        if not EVIDENCE_ID_RE.match(heid):
            fails.append(
                f'{qid}: hardNegativeEvidenceIds[{hi}] "{heid}" does not match ^ui-[0-9a-f]+#\\d+$'
            )

    # ── @4: docId 正则 ──
    doc_ids = case.get("relevantDocumentIds", [])
    for di, did in enumerate(doc_ids):
        if not DOC_ID_RE.match(did):
            fails.append(
                f'{qid}: relevantDocumentIds[{di}] "{did}" does not match ^ui-[0-9a-f]+$'
            )

    # ── @5: docId ∈ frozen-v2 doc-index ∧ canonical ──
    if doc_index is not None:
        for di, did in enumerate(doc_ids):
            doc_entry = doc_index.get(did)
            if doc_entry is None:
                fails.append(
                    f'{qid}: relevantDocumentIds[{di}] "{did}" not found in frozen-v2 doc-index'
                )
            elif not doc_entry.get("canonical", False):
                fails.append(
                    f'{qid}: relevantDocumentIds[{di}] "{did}" is non-canonical '
                    f"(dupGroup={doc_entry.get('dupGroup')}, canonicalDocId={doc_entry.get('canonicalDocId')})"
                )

    # ── @6: reviewStatus ──
    rs = case.get("reviewStatus", "")
    if rs == ALLOWED_REVIEW_STATUS:
        pass
    elif rs in DISALLOWED_REVIEW_STATUSES:
        fails.append(
            f'{qid}: reviewStatus="{rs}" is disallowed (only DRAFT allowed for Wave 2 shards)'
        )
    else:
        fails.append(f'{qid}: reviewStatus="{rs}" is not allowed (only DRAFT allowed)')

    # ── @7: grade ∈ 允许集 ──
    for qi, qrel in enumerate(qrels):
        grade = qrel.get("grade", "")
        if grade not in ALLOWED_GRADES:
            fails.append(
                f'{qid}: qrels[{qi}].grade="{grade}" not in allowed set {sorted(ALLOWED_GRADES)}'
            )

    # ── @8: tags ∈ 白名单 ──
    tags = case.get("tags", [])
    if tags:
        for ti, tag in enumerate(tags):
            if tag not in ALLOWED_TAGS:
                fails.append(
                    f'{qid}: tags[{ti}]="{tag}" not in whitelist {sorted(ALLOWED_TAGS)}'
                )

    # ── @9: source = 'llm' ──
    src = case.get("source")
    if src is None:
        fails.append(f'{qid}: source is missing (must be "{ALLOWED_SOURCE}")')
    elif src != ALLOWED_SOURCE:
        fails.append(f'{qid}: source="{src}" != "{ALLOWED_SOURCE}"')

    # ── @10: UNANSWERABLE 必须空 qrels + 空 relevantDocumentIds ──
    if case.get("answerable") is False:
        if qrels:
            fails.append(
                f"{qid}: UNANSWERABLE but qrels is non-empty ({len(qrels)} entries)"
            )
        if doc_ids:
            fails.append(
                f"{qid}: UNANSWERABLE but relevantDocumentIds is non-empty ({len(doc_ids)} entries)"
            )

    # ── @11: 每个 evidenceId 真实存在（PG 优先，回退 snapshot）──
    all_eids = collect_evidence_ids(case)
    for eid in sorted(all_eids):
        exists = False
        if pg_cursor is not None:
            try:
                exists = check_pg_evidence(eid, pg_cursor)
            except Exception:
                exists = eid in snapshot_chunk_ids if snapshot_chunk_ids else False
        elif snapshot_chunk_ids is not None:
            exists = eid in snapshot_chunk_ids
        if not exists:
            fails.append(
                f'{qid}: evidenceId "{eid}" not found in PG (id={eid} AND status=active)'
            )

    return fails


def main():
    parser = argparse.ArgumentParser(description="T-VAL【Flash】通用 shard 校验器")
    parser.add_argument(
        "--shard",
        type=str,
        default=None,
        help="shard JSONL 路径 (默认: retrieval-golden.jsonl)",
    )
    parser.add_argument(
        "--skip-pg",
        action="store_true",
        help="跳过 PG 连接，仅用 frozen snapshot 做 chunk 存在性检查",
    )
    parser.add_argument(
        "--pg-conn",
        type=str,
        default="localhost:5435/agentrt",
        help="PG 连接串 HOST:PORT/DB (默认: localhost:5435/agentrt)",
    )
    args = parser.parse_args()

    # ── 确定 shard 文件 ──
    if args.shard:
        shard_path = Path(args.shard)
    elif PROPOSAL_SHARD.exists():
        shard_path = PROPOSAL_SHARD
        print(f"[info] 使用 proposal shard: {shard_path}", file=sys.stderr)
    else:
        shard_path = DEFAULT_SHARD
        print(f"[info] 使用默认 golden shard: {shard_path}", file=sys.stderr)

    if not shard_path.exists():
        print(f"[FATAL] shard 文件不存在: {shard_path}", file=sys.stderr)
        sys.exit(2)

    # ── 加载 frozen doc-index ──
    doc_index, err = load_doc_index()
    if err:
        print(f"[warn] {err}", file=sys.stderr)
        print(f"[warn] docId canonical 检查将跳过", file=sys.stderr)

    # ── 加载 frozen snapshot ──
    snapshot_chunk_ids, err = load_snapshot_chunk_ids()
    if err:
        print(f"[warn] {err}", file=sys.stderr)
        print(f"[warn] chunk 存在性回退检查将不可用", file=sys.stderr)

    # ── PG 连接 ──
    pg_cursor = None
    pg_conn_obj = None
    if not args.skip_pg:
        try:
            import psycopg2

            parts = args.pg_conn.split("/")
            host_port = parts[0]
            dbname = parts[1] if len(parts) > 1 else "agentrt"
            if ":" in host_port:
                host, port = host_port.split(":")
                port = int(port)
            else:
                host = host_port
                port = 5435
            pg_conn_obj = psycopg2.connect(
                host=host,
                port=port,
                dbname=dbname,
                user="agserver",
                password="agserver123",
                connect_timeout=5,
            )
            pg_cursor = pg_conn_obj.cursor()
            print(f"[info] PG 已连接 {host}:{port}/{dbname}", file=sys.stderr)
        except ImportError:
            print("[warn] psycopg2 未安装，使用 frozen snapshot 回退", file=sys.stderr)
        except Exception as e:
            print(
                f"[warn] PG 连接失败 ({e})，使用 frozen snapshot 回退", file=sys.stderr
            )
    else:
        print("[info] --skip-pg，使用 frozen snapshot", file=sys.stderr)

    # ── 加载 shard ──
    cases = load_jsonl(shard_path)
    print(f"[info] 加载 {len(cases)} 条用例", file=sys.stderr)

    # ── 逐条校验 ──
    fail_details = []
    pass_count = 0
    fail_count = 0
    for idx, case in enumerate(cases):
        f = validate_case(case, idx, doc_index, snapshot_chunk_ids, pg_cursor)
        if f:
            fail_count += 1
            for detail in f:
                fail_details.append(detail)
        else:
            pass_count += 1

    # ── 报告 ──
    total = len(cases)
    report = {
        "shard": str(shard_path),
        "total": total,
        "pass": pass_count,
        "fail": fail_count,
        "failDetails": fail_details,
    }

    print(json.dumps(report, ensure_ascii=False, indent=2))

    # ── 清理 ──
    if pg_cursor:
        pg_cursor.close()
    if pg_conn_obj:
        pg_conn_obj.close()

    sys.exit(0 if fail_count == 0 else 1)


if __name__ == "__main__":
    main()
