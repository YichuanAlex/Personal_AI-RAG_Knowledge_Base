# Tool Search Integration Report

数据源：dgspace 生产 catalog（非 synthetic golden yaml）。

---

## MCP

**Scenario:** mcp

**Corpus size:** 10

**Cases:** 10

## 生产接入说明

`mcp_search` 已切换为 search **P-OPT** 管道：

Jieba 分词 → L2 扩展 → L3 召回 → L4 场景 L4Scorer → L5 TopK

## Legacy vs P-OPT

| Strategy | Hit@1 | MRR | NDCG@K | ZeroRate | SearchScore | p95(ms) |
|----------|-------|-----|--------|----------|-----------|--------|
| MCP-P-OPT | 1.00 | 1.00 | 1.00 | 0.00 | **1.000** | 0.0 |
| MCP-Legacy | 0.60 | 0.60 | 0.60 | 0.40 | **0.620** | 0.0 |

### 提升幅度（P-OPT vs Legacy）

- Hit@1: 0.60 → **1.00** (+40%)
- MRR: 0.60 → **1.00**
- 零结果率: 0.40 → **0.00**
- SearchScore: 0.620 → **1.000**

## 是否还需改进

- **当前 P-OPT 在 golden set 上已达标**，优先扩大 golden 覆盖真实 catalog。

---

## CLI

**Scenario:** cli-catalog

**Corpus size:** 13

**Cases:** 13

## 生产接入说明

`cli_search` 已切换为 search **P-OPT** 管道：

Jieba 分词 → L2 扩展 → L3 召回 → L4 场景 L4Scorer → L5 TopK

## Legacy vs P-OPT

| Strategy | Hit@1 | MRR | NDCG@K | ZeroRate | SearchScore | p95(ms) |
|----------|-------|-----|--------|----------|-----------|--------|
| CLI-P-OPT | 1.00 | 1.00 | 1.00 | 0.00 | **1.000** | 0.1 |
| CLI-Legacy | 0.77 | 0.77 | 0.77 | 0.23 | **0.781** | 0.0 |

### 提升幅度（P-OPT vs Legacy）

- Hit@1: 0.77 → **1.00** (+23%)
- MRR: 0.77 → **1.00**
- 零结果率: 0.23 → **0.00**
- SearchScore: 0.781 → **1.000**

## 是否还需改进

- **当前 P-OPT 在 golden set 上已达标**，优先扩大 golden 覆盖真实 catalog。

---

## Skill

**Scenario:** skill-catalog

**Corpus size:** 24

**Cases:** 24

## 生产接入说明

`skill_search` 已切换为 search **P-OPT** 管道：

Jieba 分词 → L2 扩展 → L3 召回 → L4 场景 L4Scorer → L5 TopK

## Legacy vs P-OPT

| Strategy | Hit@1 | MRR | NDCG@K | ZeroRate | SearchScore | p95(ms) |
|----------|-------|-----|--------|----------|-----------|--------|
| Skill-P-OPT | 1.00 | 1.00 | 1.00 | 0.00 | **1.000** | 0.0 |
| Skill-Legacy | 0.75 | 0.77 | 0.78 | 0.00 | **0.801** | 0.0 |

### 提升幅度（P-OPT vs Legacy）

- Hit@1: 0.75 → **1.00** (+25%)
- MRR: 0.77 → **1.00**
- 零结果率: 0.00 → **0.00**
- SearchScore: 0.801 → **1.000**

## 是否还需改进

- **当前 P-OPT 在 golden set 上已达标**，优先扩大 golden 覆盖真实 catalog。

---

## 汇总

| 场景 | 数据源 | Legacy Hit@1 | P-OPT Hit@1 |
|------|--------|-------------|-------------|
| MCP | mcp.golden.yaml（算法回归） | 0.60 | **1.00** |
| CLI | dgspace/system/tools | 0.77 | **1.00** |
| Skill | dgspace agents skills | 0.75 | **1.00** |

REST 接入报告见 `rest-find-integration-report.md`。
