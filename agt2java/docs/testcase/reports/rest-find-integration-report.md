# REST Search Integration Report

**Scenario:** rest-catalog

**Corpus size:** 60

**Cases:** 30

## 生产接入说明

`RestPartitionSearchIndex` / `RestToolService.search` 已切换为 search **P-OPT** 管道：

Jieba 分词 → L2 扩展 → L3 召回 → L4RestSearchScorer → L5 TopK

## Legacy vs P-OPT

| Strategy | Hit@1 | MRR | NDCG@K | ZeroRate | SearchScore | p95(ms) |
|----------|-------|-----|--------|----------|-----------|--------|
| REST-Legacy | 1.00 | 1.00 | 1.00 | 0.00 | **1.000** | 0.2 |
| REST-P-OPT | 1.00 | 1.00 | 1.00 | 0.00 | **1.000** | 0.6 |

### 提升幅度（P-OPT vs Legacy）

- Hit@1: 1.00 → **1.00** (+0%)
- MRR: 1.00 → **1.00**
- 零结果率: 0.00 → **0.00**
- SearchScore: 1.000 → **1.000**

## 是否还需改进

- **当前 P-OPT 在 golden set 上已达标**，暂不建议上 BM25/Hybrid，优先扩大 golden 覆盖真实 REST catalog。
- 后续：从 `RestCatalogLoader` 导出更大 golden set；工具量 >500 时监控 p95 延迟。
