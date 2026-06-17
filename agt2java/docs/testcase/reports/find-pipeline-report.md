# Search Pipeline Benchmark Report

**Scenario:** mcp

**Corpus size:** 10

**Cases:** 10

**TopK:** 10

## Pipeline Design (P-OPT)

```
Query → L0 IndexBuild → L1 Tokenize → L2 Expand
     → L3 Recall (UNION + fallback) → L4 Rank → L5 Merge → L6 Rerank → L7 TopK
```

| Stage | P-OPT Config |
|-------|-------------|
| L0 IndexBuild | L0IndexBuilder + L1 tokenizer |
| L1 Tokenize | L1CompositeTokenizer + L1JiebaTokenizer |
| L2 Expand | L2QueryExpander + finder/{rest,mcp,tool,skill}.yaml |
| L3 Recall | L3InvertedIndex.union + fallback 全量 |
| L4 Rank | L4WeightedFieldScorer (场景 preset) |
| L5 Merge | L5MergeStrategy |
| L6 Rerank | L6HeuristicReranker |
| L7 TopK | L7TopKSelector |

## Strategy Comparison

| Strategy | Hit@1 | MRR | NDCG@K | Recall@K | ZeroRate | P@K | p95(ms) | SearchScore |
|----------|-------|-----|--------|----------|----------|-----|---------|----------|
| P2-Jieba-Expand-FullScan | 1.00 | 1.00 | 1.00 | 1.00 | 0.00 | 0.40 | 0.2 | **1.000** |
| P3-Jieba-Expand-Union | 1.00 | 1.00 | 1.00 | 1.00 | 0.00 | 0.40 | 0.1 | **1.000** |
| P6-Jieba-Expand-HybridRRF | 1.00 | 1.00 | 1.00 | 1.00 | 0.00 | 0.40 | 0.1 | **1.000** |
| P9-Legacy-Expand-Union | 1.00 | 1.00 | 1.00 | 1.00 | 0.00 | 0.40 | 0.0 | **1.000** |
| P-OPT | 1.00 | 1.00 | 1.00 | 1.00 | 0.00 | 0.40 | 0.0 | **1.000** |
| P5-Jieba-Expand-BM25 | 1.00 | 1.00 | 1.00 | 1.00 | 0.00 | 0.40 | 0.1 | **0.999** |
| P7-Jieba-Expand-HybridRerank | 1.00 | 1.00 | 0.99 | 1.00 | 0.00 | 0.40 | 0.1 | **0.999** |
| P4-Jieba-Expand-Intersect | 1.00 | 1.00 | 0.94 | 1.00 | 0.00 | 0.74 | 0.1 | **0.991** |
| P0-Legacy-FullScan | 0.60 | 0.60 | 0.60 | 0.60 | 0.40 | 0.31 | 0.1 | **0.620** |
| P1-Jieba-FullScan | 0.60 | 0.60 | 0.60 | 0.60 | 0.40 | 0.31 | 0.1 | **0.620** |
| P8-Jieba-Union-NoExpand | 0.60 | 0.60 | 0.60 | 0.60 | 0.40 | 0.31 | 0.0 | **0.620** |

## Production Default (P-OPT)

Fixed production pipeline: **P-OPT** (same config as P3-Jieba-Expand-Union)

| Metric | Value |
|--------|-------|
| Hit@1 | 1.00 |
| MRR | 1.00 |
| NDCG@K | 1.00 |
| ZeroRate | 0.00 |
| SearchScore | **1.000** |
| p95 (ms) | 0.0 |

> Matrix best: **P2-Jieba-Expand-FullScan** (SearchScore=1.000). CI binds to P-OPT for stability.

## Bucket Analysis (P-OPT)

| Tag | Count | Hit@1 | MRR | Recall@K |
|-----|-------|-------|-----|----------|
| synonym | 1 | 1.00 | 1.00 | 1.00 |
| chinese_mixed | 4 | 1.00 | 1.00 | 1.00 |
| english | 6 | 1.00 | 1.00 | 1.00 |
| exact | 7 | 1.00 | 1.00 | 1.00 |
| noisy | 1 | 1.00 | 1.00 | 1.00 |

## Pipeline Matrix Legend

| ID | Tokenize | Expand | Recall | Rank | Merge |
|----|----------|--------|--------|------|-------|
| P0 | Legacy字级 | off | 全量 | Field | — |
| P1 | Jieba | off | 全量 | Field | — |
| P2 | Jieba | on | 全量 | Field | — |
| P3 / **P-OPT** | Jieba | on | Union | Field | — |
| P4 | Jieba | on | Intersect | Field | — |
| P5 | Jieba | on | Union | BM25 | — |
| P6 | Jieba | on | Union | Field+BM25 | RRF |
| P7 | Jieba | on | Union | Field+BM25 | RRF+Rerank |
| P8 | Jieba | off | Union | Field | — |
| P9 | Legacy | on | Union | Field | — |

