# AgentRT Retrieval Evaluation — IR Benchmark 编排计划 (Stage 3)

> Date: 2026-07-09
> Orchestrator: 主 Agent (本文件作者)
> 施工: Flash × N | 审核验收: Pro | 合并复核: 主 Agent
> 前序: `docs/plans/2026-07-08-agentrt-rag-stage-2-industrialization.md` + Stage2 handoff + Pro 验收审计报告

---

## 0. 任务定性 (必读, 防跑偏)

**当前任务不是"给 RetrievalPipeline 写几个测试"。**

目标: 把 AgentRT Retrieval Evaluation 提升到标准 **Information Retrieval Benchmark** 思维:

- TREC-style qrels (graded relevance 0/1/2/3, 评 query→evidence 相关性, 非字符串 exact match)
- BEIR-style baseline ablation (统一 corpus/query/qrels, 公平对比 5 方案)
- BRIGHT-style hard query (关键词高相似但事实错误的 hard negative)
- RAGChecker-style failure diagnosis (每个失败 query 必须归因, 不能只报 Recall@5=0.82)

**学习上述 benchmark 设计思想, 不照搬数据集。**

铁律:
- 先建裁判, 后优化算法。任何算法改动必须与上版做 regression diff。
- 未达标不要立刻加算法, 先按 Failure Attribution 汇总, 只攻击最大 failure bucket。
- 禁止改 Parser/Chunker, 除非 Retrieval Replay 明确把失败归因到对应层。
- Challenge Gate: FULL pipeline 必须挑战 baseline, 无提升则回退更简单方案。不因"更工业级/用了 reranker"就默认启用。
- Golden 禁止全 LLM 生成: 人读文档→人写核心 query→LLM 扩写变体→人审→固化。

阶段性目标: 系统实现方案逻辑**全面白盒化 + 可人肉审查留痕**, 按公开客观真实评测标准做多方案召回精度/效率横向对比, 最终给领导汇报。

---

## 1. 现状盘点 (主 Agent 已白盒核实)

### 1.1 已修复 (Pro 报告 + 主 Agent 代码复核确认为真)
- `BgeReranker:30-34` 改用 `getRerank().getBaseUrl()` + `/v1$` 剥离 → 双 `/v1` blocker 解决
- `BgeEmbedder:52-66` 真传 `BAAI/bge-m3` + baseUrl 剥 `/v1`
- `AblationRunner:82-83` 有 key 走 BgeEmbedder, 无 key 才 Mock 且显式标注
- 新增 `RetrieveMode.BM25_ONLY` (修复此前 BM25 消融实跑 HYBRID 的 bug)

### 1.2 待修 (Pro 残留 + 主 Agent 新发现)
1. **nDCG 计算 bug (真 bug, 必修)**: `RetrievalMetrics.ndcg():61-79` 第 65 行 `getRelevance(qrels, results.get(i).docId())` 按 docId 匹配, 同文档多 chunk 每个记满分, DCG 按 chunk 累加而 IDCG 按 qrel 条目累加 → nDCG=2.144>1.0。nDCG 定义域 [0,1], 输出 >1 不可作数。修法: 按 chunk `id` 匹配 qrel 或 DCG 内按 docId 去重 + 加断言 `0<=ndcg<=1` 单测。
2. **重复 schema (技术债)**: `eval/Qrel.java` vs `eval/golden/Qrel.java`、`eval/RetrievalGoldenCase.java` vs `eval/golden/RetrievalGoldenCase.java` 并存。必须合并到 `eval/golden/` 单一真源, 删冗余。
3. **unanswerable 未进消融**: AblationRunner 只跑 answerable, golden 中 5 条 unanswerable 从未评估 → Unanswerable Retrieval Precision / Hard Negative Rejection 实际未测。
4. **Golden 全 DRAFT**: 52 query 全 `reviewStatus:DRAFT`, 按铁律未经人审不能当终值。

### 1.3 致命集成隐患 (闸门 0, 索引前必解决)
- `backend/.run/agentrt.properties` 强制 `agentrt.rag.embedding.provider=mock` + `agentrt.rag.rerank.enabled=false`。
- devctl 启动 profile `dev,local`; `dev` 有真 BGE 配置 (`embedding.model=BAAI/bge-m3`, `apiKey=${SILICONFLOW_API_KEY:sk-yvdw...}`, `rerank.enabled=true`, `rerank.provider=BAAI/bge-reranker-v2-m3`, baseUrl 均 `https://api.siliconflow.cn`)。
- 若 `.run/agentrt.properties` 被外部加载覆盖, live backend 出的是 mock 向量 → 批量索引全废还要重灌 (踩"重复解析"坑)。
- **mock 与真 BGE 都是 1024 维, 维度分不出真假。** 判别探针: embed 两条同义无共词 query, cosine>0.6=真 BGE, 近 0=mock。

### 1.4 现有资产位置
- Golden: `agentrt-rag/golden/retrieval/{retrieval-golden.jsonl, retrieval-qrels.jsonl, golden-authoring-notes.md}`
- Eval 代码: `agentrt-rag/src/main/java/.../eval/` + `src/test/java/.../eval/`
- Ingest 入口: `IngestionPipeline.execute(IngestRequest)`; HTTP: `POST /api/knowledge/upload-file-async` (directory, file, title, collection) → jobId; 进度 `POST /api/knowledge/ingest-status`; 检索调试 `POST /api/knowledge/retrieve-debug` / `retrieve-test`
- 解析产物: Python `.run/data/rag-parse/<RUN_ID>/<docId>/page_N/{layout.png,res.json,page.md,...}`; Java `backend/data/artifacts/<docId>/{parsed.md,blocks.jsonl,quality.json,chunks.jsonl,chunks.md,chunk-ledger.json}`
- 向量库: PG `localhost:5435/agentrt` user `agserver`, schema `agentrt` (注意: AGENTS.md 写 5434/agserver, 实际 local 配置为 **5435/agentrt**, 以实际为准)

---

## 2. 语料库方案 (解析一次, 存对地方, 永不重复解析)

### 2.1 抽样源
`~/Downloads/2020-2025临床指南共识归档`: 9.4GB / 3504 PDF / 32 科室。**全量不可行也没必要** (VL predict 串行, 昨日一天仅解析 28 文档/266 页)。

### 2.2 抽样规格 (主 Agent 定, 破当前 6docs/32chunks 过拟合)
- 目标规模: **约 60 篇** (稍大于当前, 覆盖多科室, 破过拟合, 又控解析时长)
- 分层: 每科室 2 篇; query 密集科室 (心血管/肿瘤/内分泌/呼吸/消化/神经) 加到 3 篇
- 单篇偏好: 300KB–1.5MB 的**指南/共识/解读类** (文本清晰、query 生成价值高), 避开超大扫描本 (>5MB, 解析慢且噪声高)
- 去重: 同一指南多版本只取最新年份一版
- 确定性: 每科室按 `du -k` 升序取中位段, 结果写入可复现 manifest

### 2.3 稳定存储与幂等 (核心, 防重复解析)
- 源 PDF 复制到稳定目录: `.run/data/corpus/clinical-guidelines-v1/<dept>/<file>.pdf`
- Manifest 落盘并纳入人审: `agentrt-rag/golden/corpus/corpus-manifest.jsonl`, 每行 `{docId, dept, title, srcPath, sha256, pages, indexed:false}`
- **docId = sha256(file 内容) 前 12 位**, 全流程稳定; 重跑时 manifest 里 `indexed:true` 的**跳过**, 绝不重解析
- 索引落 PG `agentrt` schema; 解析产物落既有 artifacts 路径
- 覆盖账本: `corpus-index-ledger.json` 记录 每 docId 的 parse/chunk/embed/store 四阶段状态 + chunk 数 + 向量维度 + 真假 BGE 探针结果

---

## 3. 分工 (施工 Flash → 验收 Pro → 合并 主 Agent)

### FLASH C1 — 语料库专职 Agent (最优先, 阻塞后续全部)
**Scope: 抽样 → 并发批量解析 → 索引 → 形成语料库。不碰 Parser/Chunker 核心逻辑, 只做 OCR 规整+摄入编排。**
1. **闸门 0 先做**: 启 backend (`./devctl.sh restart backend`), 探针验证 live backend 出真 BGE (embed 两条同义 query cosine>0.6)。若为 mock: 中和 `.run/agentrt.properties` 或确保 profile 真 BGE 生效, 再验一次。**未过闸门 0 禁止批量索引。**
2. 按 §2.2 规格生成 `corpus-manifest.jsonl` (约 60 篇, 含 docId/sha256/dept/title/srcPath), 复制 PDF 到 `.run/data/corpus/clinical-guidelines-v1/`
3. 并发 (≤3, 尊重 VL 串行瓶颈) 走 `POST /api/knowledge/upload-file-async` 批量摄入, 轮询 `ingest-status`; 幂等跳过已索引
4. 产出 `corpus-index-ledger.json`: 每 docId 四阶段状态 + chunk 数 + 向量维度 + BGE 真假探针
5. 交付: manifest + ledger + "真 BGE 已确认" 证据 + 覆盖率 (成功/失败/跳过, silent skip=0)
- 验证: 至少抽 3 篇跑 `retrieve-debug` 确认真实召回 (非 mock)

### FLASH C2 — Eval 裁判修复 (可与 C1 并行, 不依赖 corpus)
1. 修 nDCG: `RetrievalMetrics.ndcg` 改 chunk-id 匹配 (或 docId 去重), 加 `RetrievalMetricsTest` 断言 `0<=ndcg<=1` + graded relevance 正确性用例
2. 合并重复 schema: 统一到 `eval/golden/{Qrel,RetrievalGoldenCase}.java`, 删 `eval/Qrel.java`、`eval/RetrievalGoldenCase.java`, 改所有引用
3. AblationRunner 纳入 unanswerable: 实现 Unanswerable Retrieval Precision + Hard Negative Rejection Rate, 保证 5 条 unanswerable 参与
- 验证: `mvn -pl agentrt-rag -Dtest=RetrievalMetricsTest,AblationRunnerTest,RetrievalGoldenLoaderTest test` 全绿

### FLASH C3 — Golden 扩充 (依赖 C1 corpus 就绪)
1. corpus 索引完成后, 按新科室文档扩 golden 到 **≥50 query** (可复用现有 52, 但需替换/补充为指向新 corpus 的真实 docId/regionId)
2. 严格分层: FACT_LOOKUP/PARAPHRASE/TERMINOLOGY/LIST/COMPARISON/MULTI_EVIDENCE/HARD_NEGATIVE/UNANSWERABLE/CROSS_SECTION/NUMERIC; 难度 30%simple/40%medium/20%hard/10%unanswerable
3. qrels graded 0/1/2/3, 一 query 多 relevant evidence, 高价值 query 标 hardNegativeEvidenceIds
4. 流程: **LLM 只做 paraphrase/hard variant 扩写**, 核心 query 从真实文档抽; 全部标 `reviewStatus:DRAFT` 等人审; 写 `golden-authoring-notes.md` 留痕来源
- 交付: 更新的 golden/qrels + 人审清单 (哪些待人工确认)

### FLASH C4 — 前端 Replay 视图 (5174 直连 live backend)
1. `temp/rag-debug-workbench` 加 "召回测试/Replay" tab
2. 展示 BM25/Dense/RRF/rerank transition/S2B parent decision/final TopK; 叠加 qrels grade 0/1/2/3; 高亮进入 TopK 的 hard negative; 显示 Failure Attribution; ablation 对比面板读 `retrieval-benchmark.json`
3. **直连 live backend** `retrieve-debug`/`retrieve-test` (非 mock JSON)
- 验证: playwright 跑 5174, 截图留痕

### PRO C5 — 真 BGE 大 corpus 验收 (依赖 C1+C2+C3 完成)
1. 在**扩充后的 ~60 篇真 BGE corpus** 上跑完整 5 方案 ablation (BM25_ONLY/VECTOR_ONLY/HYBRID_RRF/HYBRID_RRF_RERANK/FULL)
2. 全指标: Recall@1/3/5/10, MRR@10, nDCG@10(修复后), MAP(可选), Gold Evidence Recall, Evidence Coverage@K, Hard Negative Rejection Rate, Unanswerable Retrieval Precision, P50/P95, candidate/rerank count
3. Retrieval Replay: 每失败 query 输出各阶段 rank/score + Failure Attribution (13 枚举值)
4. Failure Matrix 按层汇总: Parsing/Chunking/Indexing/Dense/Lexical/Fusion/Rerank/S2B %
5. Challenge Gate 判定: FULL 能否成 default (Recall@5 不低于最佳 baseline & MRR@10/nDCG@10 提升或持平 & Hard Neg Rejection 不降 & P95 达标), 否则回退
6. 回答 9 问 (见 §4)
- **禁止 Mock 冒充; golden 未人审的指标标注为初值。**

### 主 Agent (我) — 编排 + 合并复核
- 出本计划 + 抽样规格 + 闸门定义
- 各 Flash 交付后逐个白盒核对 (读 diff/产物, 不盲收)
- 接收 Pro C5 报告, 合并检查、下修不可信结论、汇总最终阶段成果给领导

---

## 4. 最终必须回答的 9 问 (给领导汇报的核心)
1. 当前默认 Retrieval Pipeline 是什么?
2. 为什么选它?
3. vs BM25-only 提升多少?
4. vs Vector-only 提升多少?
5. RRF 到底救回哪些 query?
6. Reranker 到底纠正哪些 hard negative?
7. S2B 到底提升哪些 multi-evidence query?
8. 当前最大失败来源是什么?
9. 下一步最该优化哪一层?

## 5. 内部工程验收目标 (非公开 SOTA 声明)
- 关键 FACT_LOOKUP Recall@5 ≥ 0.95 | 全 answerable Recall@5 ≥ 0.90 | MRR@10 ≥ 0.75
- Gold Evidence provenance coverage = 100% | Golden asset missing = FAIL | query skip = 0 | silent skip = 0

## 6. 产物清单
`retrieval-golden.jsonl` / `retrieval-qrels.jsonl` / `retrieval-benchmark.{json,md}` / `retrieval-replay/{queryId}.{json,md}` / `retrieval-failure-matrix.md` / `ablation-comparison.md` / `corpus-manifest.jsonl` / `corpus-index-ledger.json`

## 7. 执行顺序
1. **C1 闸门 0** (真 BGE 确认) — 阻塞一切
2. C1 语料库 ∥ C2 裁判修复 (并行)
3. C1 完成 → C3 golden 扩充 ∥ C4 前端
4. C2+C3 完成 → Pro C5 大 corpus 真实 ablation + 9 问
5. 主 Agent 合并复核 → 领导汇报
