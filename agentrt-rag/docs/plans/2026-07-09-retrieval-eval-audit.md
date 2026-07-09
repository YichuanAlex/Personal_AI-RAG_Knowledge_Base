# RAG 检索评测体系审计报告

> 日期：2026-07-09  
> 审计范围：`agentrt-rag` 模块现有评测体系  
> 审计人：Flash-1

---

## 1. RERANKER_FIX

### Before
`BgeReranker.java:30` 用 `properties.getEmbedding().getBaseUrl()`  
→ 值 = `"https://api.siliconflow.cn/v1"`  
→ 拼 `baseUrl + "/v1/rerank"`  
→ **`https://api.siliconflow.cn/v1/v1/rerank`**（双 `/v1`，API 必 404）

### After
优先 `properties.getRerank().getBaseUrl()`（值 `"https://api.siliconflow.cn"`），
空则回退 `embedding.baseUrl` 去尾部 `/v1`：
```java
String rerankBase = properties.getRerank().getBaseUrl();
if (rerankBase != null && !rerankBase.isEmpty()) {
    this.baseUrl = rerankBase.replaceAll("/v1$", "");
} else {
    this.baseUrl = properties.getEmbedding().getBaseUrl().replaceAll("/v1$", "");
}
```

### 测试
`BgeRerankerTest` — 4 cases 全绿：
1. default rerank.baseUrl → `https://api.siliconflow.cn/v1/rerank`
2. rerank.baseUrl 空 → fallback embedding.baseUrl 去重 → 同上
3. rerank.baseUrl 带尾部 `/v1` → 去重
4. 有 apiKey → 能组装正确 URL + 取到 key

### 隐患
`RagStressTest.java:165` 中 `BgeReranker` 构造传 `props`。
修复前 stress test 的 rerank 请求实际打到错误 URL，数据需重新验证。

---

## 2. 现有 golden 集结构

### `testcase/rag/golden-queries.md`
- 43 queries：Cat1=25（单文档可答）、Cat2=10（跨文档）、Cat3=8（应弃答）
- 期望标注：关键词列表（字符串级），**非 graded relevance**
- 无 qrels 格式（没有 query-doc 对的 judged relevance level 0-3）
- 无多级相关度

### 测试类断言方式

| 测试类 | Embedder | 断言 | 指标 |
|--------|----------|------|------|
| `RagEvalBaselineTest` | Mock（确定性哈希） | avgR3≥0, avgMRR≥0 | recall@3, MRR |
| `RagEvalExtendedTest` | Mock（同上） | r@3≥0.45, r@5≥0.60, MRR≥0.35 | recall@3/5, MRR, 分组 |
| `RagEvalRealBgeTest` | 真实 BGE-M3 | r@3≥0.55, r@5≥0.70, MRR≥0.45 | 同上 + 延迟 |
| `RagStressTest` | 真实 BGE-M3 | r@3≥0.40, r@5≥0.50 | 同上 + 分组 |

**结论：目前是字符串关键词匹配 + per-chunk strict matching，非 TREC qrels graded。**

---

## 3. RetrievalPipeline 可观测性

### `executeDebug()` 输出 stages

`DebugRetrieveResult.stages` 含：

| stageName | data 类型 | 含分数? | replay 可用? |
|-----------|-----------|---------|-------------|
| `queryPlan` | `QueryPlan` | N/A | ✅ 模式/过滤 |
| `rrfCandidates` | `List<ScoredRecord>` | ✅ RRF 融合后分数 | ✅ 可复用 |
| `diversityPooled` | `List<ScoredRecord>` | ✅ | 可选 |
| `reranked` | `List<ScoredRecord>` | ✅ rerank 分数 | ✅ |
| `parentExpanded` | `List<KnowledgePassage>` | ✅ | ✅ |
| `selectedEvidence` | `List<EvidenceSelection>` | 有 relevance | ✅ |
| `evidencePacket` | `EvidencePacket` | N/A | ✅ |
| `groundedAnswer` | `GroundedAnswer` | N/A | ✅ |
| `finalPassages` | `List<KnowledgePassage>` | ✅ 最终分数 | ✅ |

### 可复用字段（per record）
- `ScoredRecord`: `id`, `docId`, `content`, `score`, `metadata`, `sourceUri`
- `KnowledgePassage`: `id`, `docId`, `content`, `score`, `metadata`, `sourceUri`

### 缺口
- **BM25 lane 和 Dense lane 各自分数在 RRF 前不可见** — `rrfCandidates` 已是融合后，原始 lane 分数丢失
- **无法单独 replay BM25 或 Dense 路径** — 需要修改 `StageCollector` 在 lane 合并前打点

---

## 4. GAP_LIST（对照 RAG实施规格.md §10 九节）

| 节 | 要求 | 现状 | 缺口 |
|----|------|------|------|
| ① recall@k | ✅ 已实现 | per-chunk strict recall@3/5 | 无 |
| ② MRR | ✅ 已实现 | per-query 首个相关 chunk 排名倒数 | 无 |
| ③ nDCG@k graded | ❌ 未实现 | 无 qrels、无 graded relevance 标注 | **缺 qrels graded** |
| ④ Evidence Coverage | ❌ 未实现 | 不测量"生成结果是否被检索证据支撑" | **缺 Evidence Coverage** |
| ⑤ Hard Negative Rejection | ⚠️ 极简 | 仅 Cat3 maxScore < 0.8 红线（单阈值） | **缺 Hard Negative Rejection 指标** |
| ⑥ Unanswerable Precision | ⚠️ 极简 | 仅断言 maxScore < 0.8（不分 zero-shot） | **缺 Unanswerable Precision** |
| ⑦ Failure Attribution | ⚠️ 半自动 | evalPerQueryDiag 输出 missing keywords，但无系统化根因分类 | **缺 Failure Attribution** |
| ⑧ Ablation Runner | ❌ 未实现 | 手动跑不同模式对比，无自动化 ablation 工具 | **缺 ablation runner** |
| ⑨ Challenge Gate | ❌ 未实现 | 无自动化 pass/fail 门禁 | **缺 challenge gate** |

### 补充缺口
- **Generative 评估**（faithfulness / answer relevancy） — 未实现
- **延迟分位数** — RealBgeTest 有平均延迟，但无 p95/p99
- **回归基线对比** — 无版本间比较（每次改检索逻辑需手动保存结果）

---

## 5. RETRIEVE_DEBUG_STAGES（replay 可复用字段）

| 字段 | 来源 stage | 类型 | 说明 |
|------|-----------|------|------|
| queryPlan.mode | queryPlan | RetrieveMode | VECTOR_ONLY/HYBRID/HYBRID_RERANK |
| queryPlan.filters | queryPlan | Map | 结构化过滤标签 |
| candidates.id | rrfCandidates | String | chunk id（可追溯原文） |
| candidates.docId | rrfCandidates | String | 父文档 id |
| candidates.content | rrfCandidates | String | chunk 正文 |
| candidates.score | rrfCandidates | double | RRF 融合后分数（可 replay rerank 前排序） |
| candidates.metadata | rrfCandidates | Map | 标签/属性 |
| reranked.score | reranked | double | rerank 后 cross-encoder 分数 |
| finalPassages[*] | finalPassages | KnowledgePassage | 最终输出（含 S2B 扩展后内容） |

**replay 受限**：单 lane（BM25/Dense）分数不可见，需在 `StageCollector` 加 `bm25Raw` / `denseRaw` 两个 stage 记录 lane 原始结果。

---

## 6. BLOCKERS

| # | 阻塞项 | 影响 | 建议 |
|---|--------|------|------|
| B1 | **RagStressTest 用 BgeReranker 但 URL 错误** | stress 数据中 rerank 路径全为无效请求，评估分数可能偏低 | 修 URL 后 rerun stress test 对比 Δ |
| B2 | **缺少 qrels 标注** | 无法计算 nDCG、无法做 graded evaluation | 设计 qrels 格式：每 query 对 top 候选做 0-3 级标注 |
| B3 | **BM25/Dense lane 分数 pipeline 内不暴露** | `rrfCandidates` 已融合，无法单独评估单路质量 | `StageCollector` 加 `bm25Raw` + `denseRaw` 两个 stage |
| B4 | **无自动化 ablation** | 每次改检索逻辑需要手动跑 3+ 模式对比 | 建 `AblationRunner` 接受配置列表，输出对比表 |
| B5 | **无 baseline 版本化** | 无法检测回归（改代码后 recall 是否下降） | 评估结果落 JSON 文件，加 `git tag` 存 snapshot |
| B6 | **Spec §10 "nDCG@k" 标注为必做但从未实现** | 与规格不符 | 优先级高于 ablation，先建 qrels 再实现 nDCG |