# Tool Find Integration Report

MCP / CLI / Skill 生产检索接入 find P-OPT 的 Legacy vs P-OPT 对比。

---

<!-- MCP -->

## MCP

**Scenario:** mcp

**Corpus size:** 10

**Cases:** 10

## 生产接入说明

`mcp_search` 已切换为 find **P-OPT** 管道：

Jieba 分词 → QueryExpander → InvertedIndex.union → 场景 Scorer → TopK

## Legacy vs P-OPT

| Strategy | Hit@1 | MRR | NDCG@K | ZeroRate | FindScore | p95(ms) |
|----------|-------|-----|--------|----------|-----------|--------|
| MCP-P-OPT | 1.00 | 1.00 | 1.00 | 0.00 | **1.000** | 0.0 |
| MCP-Legacy | 0.60 | 0.60 | 0.60 | 0.40 | **0.620** | 0.2 |

### 提升幅度（P-OPT vs Legacy）

- Hit@1: 0.60 → **1.00** (+40%)
- MRR: 0.60 → **1.00**
- 零结果率: 0.40 → **0.00**
- FindScore: 0.620 → **1.000**

## 是否还需改进

- **当前 P-OPT 在 golden set 上已达标**，优先扩大 golden 覆盖真实 catalog。

---

<!-- CLI -->

## CLI

**Scenario:** cli

**Corpus size:** 11

**Cases:** 10

## 生产接入说明

`cli_search` 已切换为 find **P-OPT** 管道：

Jieba 分词 → QueryExpander → InvertedIndex.union → 场景 Scorer → TopK

## Legacy vs P-OPT

| Strategy | Hit@1 | MRR | NDCG@K | ZeroRate | FindScore | p95(ms) |
|----------|-------|-----|--------|----------|-----------|--------|
| CLI-P-OPT | 1.00 | 1.00 | 0.97 | 0.00 | **0.996** | 0.0 |
| CLI-Legacy | 0.70 | 0.75 | 0.75 | 0.20 | **0.755** | 0.0 |

### 提升幅度（P-OPT vs Legacy）

- Hit@1: 0.70 → **1.00** (+30%)
- MRR: 0.75 → **1.00**
- 零结果率: 0.20 → **0.00**
- FindScore: 0.755 → **0.996**

## 是否还需改进

- **当前 P-OPT 在 golden set 上已达标**，优先扩大 golden 覆盖真实 catalog。

---

<!-- Skill -->

## Skill

**Scenario:** skill

**Corpus size:** 8

**Cases:** 8

## 生产接入说明

`skill_search` 已切换为 find **P-OPT** 管道：

Jieba 分词 → QueryExpander → InvertedIndex.union → 场景 Scorer → TopK

## Legacy vs P-OPT

| Strategy | Hit@1 | MRR | NDCG@K | ZeroRate | FindScore | p95(ms) |
|----------|-------|-----|--------|----------|-----------|--------|
| Skill-P-OPT | 1.00 | 1.00 | 0.99 | 0.00 | **0.998** | 0.0 |
| Skill-Legacy | 0.38 | 0.56 | 0.70 | 0.00 | **0.599** | 0.1 |

### 提升幅度（P-OPT vs Legacy）

- Hit@1: 0.38 → **1.00** (+63%)
- MRR: 0.56 → **1.00**
- 零结果率: 0.00 → **0.00**
- FindScore: 0.599 → **0.998**

## 是否还需改进

- **当前 P-OPT 在 golden set 上已达标**，优先扩大 golden 覆盖真实 catalog。

---

## 汇总

| 场景 | Legacy Hit@1 | P-OPT Hit@1 | Legacy FindScore | P-OPT FindScore |
|------|-------------|-------------|------------------|----------------|
| MCP | 0.60 | **1.00** | 0.620 | **1.000** |
| CLI | 0.70 | **1.00** | 0.755 | **0.996** |
| Skill | 0.38 | **1.00** | 0.599 | **0.998** |

REST 接入报告见 `rest-find-integration-report.md`。
