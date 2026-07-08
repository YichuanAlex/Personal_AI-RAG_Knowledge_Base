# AgentRT RAG Stage 2 Industrialization Plan

> **执行说明：** 使用 subagent-driven-development 或按本文 Wave 顺序下发给 Flash/Pro。每个 Task 完成后必须把报告交回主 agent，由主 agent 合并验收。

## 执行前必读

**目标：** 把现有 `agentrt-rag` 从“可跑通的 RAG 闭环”升级为“可回归、可验收、可并发施工、可给老板汇报”的工业级质量系统。

**代码库位置：** `/Users/yyy/Work/ws/ihs_agtjava`

**默认改动范围：** `agentrt-rag/` 与本文档。除边界检查外，不改 `agt2java/core/memory`、`chatmsg`、`chat`、`sess`、`tools` 既有逻辑。

**技术栈：** Java 17、Spring Boot 3.4.5、Spring AI 1.1.7、Maven、MyBatis、PostgreSQL/pgvector、jieba-analysis、JUnit 5。

**当前基线：**
- `RagService`、`DefaultRagService`、`IngestionPipeline`、`RetrievalPipeline` 已存在。
- `PgVectorStore`、`BgeEmbedder`、`BgeReranker`、`QueryTransformer`、`ReaderRegistry` 已存在。
- Docling、MinerU、PaddleOCR-VL、VisionCrossChecker、QualityGate、ArtifactPersister 已存在。
- `golden/GUIDELINE.md`、OmniDocBench converter、parse scorer/report writer 已存在。
- Parse golden self-check 是已完成基线；不要重新规划“做 golden 基建”。
- OmniDocBench converted golden set 已作为 seed golden set 使用。

**明确不做：**
- 不做 GraphRAG。
- 不做 OWL/SWRL 本体推理。
- 不改写 `core/memory`。
- 不改 `chatmsg`。
- 不做 Agent 运行时自动摄入文档。
- 不重新造 Spring AI 已有抽象。

**本地验证命令：**
- Java 版本：`java -version`
- Maven 版本：`mvn -version`
- 模块全测：`mvn -pl agentrt-rag test`
- Parser gate：`mvn -pl agentrt-rag -Dtest=ParseGoldenBenchmark test`
- OmniDocBench gate：`mvn -pl agentrt-rag -Dtest=OmniDocBenchParserBenchmarkTest test`
- Retrieval gate：`mvn -pl agentrt-rag -Dtest=RagEvalBaselineTest test`
- Extended retrieval gate：`mvn -pl agentrt-rag -Dtest=RagEvalExtendedTest test`
- PG gate：`mvn -pl agentrt-rag -Dtest=RagPgEvalTest test`
- Real BGE gate：`mvn -pl agentrt-rag -Dtest=RagEvalRealBgeTest test`

---

## 文件变更清单

### 新建文件
- `docs/plans/2026-07-08-agentrt-rag-stage-2-industrialization.md` — Stage 2 顶层计划、波次、提示词、验收门。
- `docs/plans/2026-07-08-agentrt-rag-stage-2-baseline-report.md` — Wave 1 产出。
- `docs/plans/2026-07-08-agentrt-rag-stage-2-acceptance-matrix.md` — Wave 2 产出。
- `docs/plans/2026-07-08-agentrt-rag-stage-2-report-contract.md` — Wave 4A 产出。
- `docs/plans/2026-07-08-agentrt-rag-stage-2-wiring-boundary-report.md` — Wave 4B 产出。
- `docs/plans/2026-07-08-agentrt-rag-stage-2-deployment-modes.md` — Wave 4E 产出。
- `docs/plans/2026-07-08-agentrt-rag-stage-2-final-review.md` — Wave 5 产出。

### 允许后续任务修改的文件范围
- `agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/golden/**` — parser gate/report hardening。
- `agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/retrieve/**` — retrieval eval gate 所需的最小修复。
- `agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/ingest/**` — ingestion/artifact/reader reliability gate 所需的最小修复。
- `agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/store/**` — pgvector/JSONB/idempotency gate 所需的最小修复。
- `agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/**` — 对应测试与评估门。
- `agentrt-rag/golden/**` — 只允许新增非敏感 golden metadata 或报告输入；不要重写已有 golden 规范。

### 禁止修改
- `chatmsg/**`
- `agt2java/src/main/java/**/core/memory/**`
- 与 RAG 无关的主系统逻辑

---

## Stage 2 定义

Stage 2 不是"继续把 RAG 从零实现一遍"，而是把现有 RAG 能力变成工程可控系统：每次改 parser、retrieval、ingestion、store、report，都能用固定命令跑出质量数字、失败原因、回归差异、报告路径和边界合规结论。

同时，Stage 2 必须补上老板七层路线图里现有代码完全没碰过的三层（Wave 4C/4D/4E 新增，2026-07-08 补充）：
- **版本管理（增量更新+三级联动）**：目前 `content_hash` 只做 chunk 级去重，没有 doc 级 `parser_version`/`extraction_hash` 持久化字段，也没有"原文变更 → chunk 重跑 → embedding 重算"三级联动机制。重新摄入同一文档会静默产生孤儿 chunk 风险未被测试覆盖。
- **服务层证据等级/引用**：`KnowledgePassage` 只有 `score`+`sourceUri`，没有 citation contract（LlamaIndex `CitationQueryEngine` 模式）和 faithfulness/evidence grading gate（Ragas 模式）。检索结果目前无法证明"答案确实基于检索内容"。
- **部署模式（本地/服务器/混合）**：代码里已经隐含支持（`RagAutoConfiguration` 自建 HikariCP vs 复用 `agentrtDataSource`；PaddleOCR-VL/BGE/Reranker 都是可远程可本地的 HTTP 服务），但从未写成决策文档，没人能一眼看出"哪种部署组合是官方支持的"。

最终交付形态：
- 一个明确的 acceptance matrix。
- 三条可并行质量线：Parser、Retrieval、Ingestion/Persistence。
- 一个统一报告合同。
- 一个 wiring boundary 检查报告。
- 一个增量索引/版本管理实现 + 测试。
- 一个证据等级/引用契约实现 + 测试。
- 一个部署模式决策文档。
- 一个 Pro 最终验收报告（覆盖以上全部）。

---

## Wave 1: Baseline Inventory

**本任务目标：** 盘点现有 `agentrt-rag` 已完成能力，防止 Flash 重复做 Phase 1/Phase 2 已完成内容。

**负责人：** Flash 起草，Pro 审 scope creep。

**涉及文件：**
- 读取：`docinfos/设计方案/RAG实施规格.md`
- 读取：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/**`
- 读取：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/**`
- 输出：`docs/plans/2026-07-08-agentrt-rag-stage-2-baseline-report.md`

**前置条件：** 无。

**下发给 Flash 的提示词：**

```text
TASK: Build AgentRT RAG Stage 2 baseline inventory.

EXPECTED OUTCOME: Create docs/plans/2026-07-08-agentrt-rag-stage-2-baseline-report.md listing what is already implemented and what remains for industrialization.

REQUIRED TOOLS: Read, rg, Maven test commands only if needed. Do not edit source code.

MUST DO:
- Treat parse golden benchmark and OmniDocBench seed set as existing baseline.
- List existing parser, ingestion, retrieval, store, report, eval, and config components.
- Mark each item as Completed, Needs Gate, Needs Report, or Needs Pro Decision.
- Name exact files and tests that prove each component exists.
- State explicitly that GraphRAG, OWL/SWRL, core/memory rewrite, and chatmsg changes are non-goals.

MUST NOT DO:
- Do not implement code.
- Do not change tests.
- Do not plan new RAG architecture.
- Do not edit chatmsg or core/memory.

CONTEXT:
- Repo: /Users/yyy/Work/ws/ihs_agtjava
- Module: agentrt-rag
- Key files: DefaultRagService.java, IngestionPipeline.java, RetrievalPipeline.java, RagProperties.java, ParseGoldenBenchmark.java, RagEvalBaselineTest.java, RagEvalExtendedTest.java.
```

**验收方式：**
- Baseline report 存在。
- Report 中 parser golden 标为 Completed Baseline。
- Report 没有把 Phase 1 的 RagService、PgVectorStore、Hybrid retrieval 当作新建任务。

---

## Wave 2: Acceptance Matrix

**本任务目标：** 把 Stage 2 变成可验收矩阵，每条质量线都有命令、产物、通过条件、失败条件、责任人。

**负责人：** Pro 主导，Flash 可先草拟。

**涉及文件：**
- 新建：`docs/plans/2026-07-08-agentrt-rag-stage-2-acceptance-matrix.md`
- 读取：Wave 1 baseline report

**前置条件：** Wave 1 完成。

**下发给 Pro 的提示词：**

```text
TASK: Define AgentRT RAG Stage 2 acceptance matrix.

EXPECTED OUTCOME: Create docs/plans/2026-07-08-agentrt-rag-stage-2-acceptance-matrix.md with measurable gates for parser, retrieval, ingestion, persistence, reports, and wiring.

REQUIRED TOOLS: Read, rg. No source edits.

MUST DO:
- For every gate, include owner, command, expected artifact, pass condition, fail condition, and report-back format.
- Include Java 17 and Maven gates.
- Include these tests when relevant: ParseGoldenBenchmark, OmniDocBenchParserBenchmarkTest, RagEvalBaselineTest, RagEvalExtendedTest, RagPgEvalTest, RagEvalRealBgeTest, reader/parser/store tests.
- Define which gates Flash can run and which gates require Pro approval.
- Define threshold-change rule: any parser/retrieval threshold change requires Pro rationale.

MUST NOT DO:
- Do not add GraphRAG/OWL/SWRL work.
- Do not require chatmsg changes.
- Do not require core/memory rewrites.
- Do not invent manual-only acceptance without command evidence.

CONTEXT:
- Stage 2 goal: industrial quality gates and reportability for existing agentrt-rag.
- Existing parse golden baseline is already complete.
```

**验收方式：**
- Matrix 每行都有 command 或明确“文档检查”。
- Matrix 能直接指导 Wave 3 三个 Flash 并发任务。

---

## Wave 3A: Parser Quality Gate Hardening

**本任务目标：** 把现有 parse golden / OmniDocBench 能力变成稳定门禁：失败可定位、回归可比较、报告可交付。

**负责人：** Flash 实施，Pro 审 scoring semantics。

**涉及文件：**
- 可改：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/golden/**`
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/golden/**`
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/eval/ParseGoldenBenchmark.java`
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/eval/OmniDocBenchParserBenchmarkTest.java`

**前置条件：** Wave 2 acceptance matrix 完成。

**下发给 Flash 的提示词：**

```text
TASK: Harden parser quality gate for existing AgentRT RAG parse golden baseline.

EXPECTED OUTCOME: Parser gate produces stable pass/fail output, document-level deltas, category-level deltas, and report paths without rebuilding converter or golden baseline.

REQUIRED TOOLS: Read, rg, apply_patch, lsp_diagnostics, Maven focused tests.

MUST DO:
- Start with focused tests that describe missing gate/report behavior.
- Use existing GoldenDocument, PredictedDocument, ParseGoldenScorer, ParseBenchmarkReportWriter, ParseInspectionReportWriter, OmniDocBenchGoldenConverter, and ParseGoldenBenchmark.
- Preserve existing golden GUIDELINE contract.
- Run mvn -pl agentrt-rag -Dtest=ParseGoldenBenchmark test.
- Run mvn -pl agentrt-rag -Dtest=OmniDocBenchParserBenchmarkTest test.
- Report files changed, metrics affected, command output summary, and residual risks.

MUST NOT DO:
- Do not create a second golden schema.
- Do not re-convert OmniDocBench unless a failing test proves conversion bug.
- Do not weaken thresholds to pass.
- Do not edit retrieval or store code unless Pro approves.

CONTEXT:
- Existing parse golden self-check is baseline.
- Stage 2 asks for industrial gate/report hardening, not parser engine rebuild.
```

**验收方式：**
- Focused parser tests pass.
- Failure output names exact document or category.
- Report artifact path is deterministic.

---

## Wave 3B: Retrieval Evaluation Gate Hardening

**本任务目标：** 把 retrieval eval 从“测试存在”升级为固定质量门，覆盖 recall、MRR、rerank、query transform、noise/negative query。

**负责人：** Flash 实施，Pro 审 thresholds。

**涉及文件：**
- 可改：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/retrieve/**`
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/eval/RagEvalBaselineTest.java`
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/eval/RagEvalExtendedTest.java`
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/eval/RagPgEvalTest.java`
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/eval/RagEvalRealBgeTest.java`

**前置条件：** Wave 2 acceptance matrix 完成。

**下发给 Flash 的提示词：**

```text
TASK: Harden retrieval evaluation gates for AgentRT RAG.

EXPECTED OUTCOME: Retrieval quality has repeatable gates for recall@k, MRR, negative query behavior, query transform behavior, rerank mode, and fallback behavior.

REQUIRED TOOLS: Read, rg, apply_patch, lsp_diagnostics, Maven focused tests.

MUST DO:
- Start with tests before implementation changes.
- Preserve existing RetrievalPipeline public behavior unless test proves regression.
- Document any threshold change and mark it Pro-review-required.
- Run mvn -pl agentrt-rag -Dtest=RagEvalBaselineTest test.
- Run mvn -pl agentrt-rag -Dtest=RagEvalExtendedTest test.
- Run mvn -pl agentrt-rag -Dtest=RagPgEvalTest test if local PG is available; if unavailable, report exact reason.
- Run mvn -pl agentrt-rag -Dtest=RagEvalRealBgeTest test if BGE service/API config is available; if unavailable, report exact reason.

MUST NOT DO:
- Do not add GraphRAG or HyDE.
- Do not change parser golden code.
- Do not weaken recall/MRR gates without Pro approval.
- Do not edit chatmsg or core/memory.

CONTEXT:
- RetrievalPipeline already supports HYBRID, VECTOR_ONLY, HYBRID_RERANK, RRF, fallback, query transform, and small-to-big.
```

**验收方式：**
- Retrieval gate output includes metric summary and failure reason.
- Negative queries do not silently pass as relevant retrieval.
- Threshold edits are separately flagged for Pro.

---

## Wave 3C: Ingestion/Persistence Reliability Gate

**本任务目标：** 固化 ingest、reader registry、parser fallback、metadata JSONB、artifact persistence、idempotency 的回归门。

**负责人：** Flash 实施，Pro 审 DB/data contract。

**涉及文件：**
- 可改：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/ingest/**`
- 可改：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/store/**`
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/ingest/**`
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/store/**`

**前置条件：** Wave 2 acceptance matrix 完成。

**下发给 Flash 的提示词：**

```text
TASK: Harden ingestion and persistence reliability gates for AgentRT RAG.

EXPECTED OUTCOME: Focused tests cover ingest idempotency, metadata JSONB persistence, reader routing, parser fallback, artifact persistence, and recoverable failure reporting.

REQUIRED TOOLS: Read, rg, apply_patch, lsp_diagnostics, Maven focused tests.

MUST DO:
- Start with focused regression tests.
- Use existing IngestionPipeline, ReaderRegistry, PgVectorStore, ArtifactPersister, QualityGate, VisionCrossChecker contracts.
- Preserve existing API records unless test proves contract bug.
- Run mvn -pl agentrt-rag -Dtest=ReaderTests test.
- Run mvn -pl agentrt-rag -Dtest=ParserEngineTest test.
- Run mvn -pl agentrt-rag -Dtest=ArtifactPersisterTest test.
- Run mvn -pl agentrt-rag -Dtest=IngestionPipelineBlockMetaTest test.
- Run mvn -pl agentrt-rag -Dtest=PgVectorStoreTest test if local PG is available; if unavailable, report exact reason.

MUST NOT DO:
- Do not change public RagService semantics unless Pro approves.
- Do not introduce new database engine.
- Do not edit retrieval eval thresholds.
- Do not edit chatmsg or core/memory.

CONTEXT:
- IngestionPipeline already supports ReaderRegistry, chunking, contextualizer, medical tagging, batch embedding fallback, delete-before-overwrite, metadata merge, and quality info.
```

**验收方式：**
- Reliability tests pass or blocked by named external service.
- JSONB/idempotency behavior has direct test evidence.
- Artifact output path is deterministic and reported.

---

## Wave 4A: Report Contract Industrialization

**本任务目标：** 统一 Parser、Retrieval、Ingestion 三条质量线的报告格式，让主 agent 不读全量日志也能判断可合并性。

**负责人：** Flash 起草，Pro 审。

**涉及文件：**
- 新建：`docs/plans/2026-07-08-agentrt-rag-stage-2-report-contract.md`
- 可改：已有 report writer 的最小字段补齐代码，仅当 Wave 3 证明需要。

**前置条件：** Wave 3A、3B、3C 完成。

**下发给 Flash 的提示词：**

```text
TASK: Define report contract for AgentRT RAG Stage 2 gates.

EXPECTED OUTCOME: Create docs/plans/2026-07-08-agentrt-rag-stage-2-report-contract.md describing one human-readable and one machine-readable report shape.

REQUIRED TOOLS: Read, apply_patch. Only edit docs unless a missing report field already has failing test evidence.

MUST DO:
- Report must include command run, dataset count, git SHA if available, pass/fail, metrics, top regressions, artifact path, skipped gates, and residual risks.
- Define worker report format for Flash returning to main agent.
- Define Pro review format for approving or blocking threshold changes.
- Keep report fields stable across parser, retrieval, ingestion, and persistence.

MUST NOT DO:
- Do not build a new reporting framework.
- Do not add UI.
- Do not use emoji.
- Do not change thresholds.

CONTEXT:
- Existing report writers: ParseBenchmarkReportWriter and ParseInspectionReportWriter.
```

**验收方式：**
- Report contract can be used by all Wave 3 workers.
- Main agent can decide approve/revise/block from the report alone.

---

## Wave 4B: Wiring Boundary Checks

**本任务目标：** 验证 `agentrt-rag` 与主系统边界，没有越界 import、没有 `chatmsg` 改动、没有 `core/memory` 改写。

**负责人：** Flash 检查，Pro 审边界。

**涉及文件：**
- 新建：`docs/plans/2026-07-08-agentrt-rag-stage-2-wiring-boundary-report.md`
- 只读：`pom.xml`
- 只读：`agt2java/pom.xml`
- 只读：`agentrt-rag/pom.xml`
- 只读：`agentrt-rag/src/main/java/**`

**前置条件：** Wave 3A、3B、3C 完成。

**下发给 Flash 的提示词：**

```text
TASK: Verify AgentRT RAG wiring boundaries.

EXPECTED OUTCOME: Create docs/plans/2026-07-08-agentrt-rag-stage-2-wiring-boundary-report.md with evidence that forbidden boundaries were not touched.

REQUIRED TOOLS: rg, Read. No source edits.

MUST DO:
- Check agentrt-rag does not import core/memory, chat, sess, or chatmsg business classes.
- Check Stage 2 diffs do not include chatmsg changes.
- Check any main-system touch is listed as allowed wiring only.
- Check public dependency surface remains RagService/API DTOs where possible.
- Report exact rg commands and result summary.

MUST NOT DO:
- Do not fix wiring while checking.
- Do not edit source files.
- Do not add new integration seams.

CONTEXT:
- Project rule: default change scope is agentrt-rag. chatmsg is forbidden unless user explicitly解除.
```

**验收方式：**
- Boundary report contains commands and exact pass/fail summary.
- Any boundary violation blocks Wave 5.

---

## Wave 4C: 增量索引 + 版本管理三级联动

**本任务目标：** 补上老板七层路线图的"版本管理（增量更新+三级联动）"。当前只有 chunk 级 `content_hash` 去重，缺 doc 级版本字段和"原文变→chunk 变→embedding 变"的联动与孤儿清理。

**负责人：** Flash 实施，Pro 审 schema/data contract。

**涉及文件：**
- 可改：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/store/PgVectorStore.java`（`ensureSchema`、`upsert`、`deleteByDoc`）
- 可改：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/ingest/IngestionPipeline.java`（版本字段写入 + 孤儿清理）
- 可改：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/api/IngestResult.java`（如需回传 reused/reembedded 计数）
- 可改：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/spi/VectorRecord.java`（如需承载版本字段）
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/store/PgVectorStoreTest.java`
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/ingest/**`

**前置条件：** Wave 2 acceptance matrix 完成。可与 3A/3B/3C 并行（改动文件与 3C 有交集，需与 3C 排队或由主 agent 分配同一 Flash 串行做 3C→4C）。

**下发给 Flash 的提示词：**

```text
TASK: Implement incremental indexing and three-level version linkage for AgentRT RAG.

EXPECTED OUTCOME: Re-ingesting a changed document updates only changed chunks, re-embeds only changed chunks, and removes orphaned chunks. Unchanged documents skip re-embedding. Version fields are persisted at doc level.

REQUIRED TOOLS: Read, rg, apply_patch, lsp_diagnostics, Maven focused tests.

MUST DO:
- Start with a failing test that re-ingests a modified doc and asserts: changed chunks updated, unchanged chunks reused (not re-embedded), removed chunks deleted (no orphans).
- Add doc-level columns via ensureSchema ALTER ... ADD COLUMN IF NOT EXISTS: source_hash TEXT, parser_version TEXT, chunker_version TEXT, embedding_model_version TEXT (do not drop or rename existing columns).
- Persist these versions on upsert; compute source_hash from full source content.
- On re-ingest: compare per-chunk content_hash; keep matching chunks; only embed new/changed chunks; delete chunks whose seq no longer exists (orphan cleanup) within the same doc/scope/collection.
- Follow the existing LlamaIndex-style strategy semantics documented in the plan: UPSERTS_AND_DELETE.
- Run mvn -pl agentrt-rag -Dtest=PgVectorStoreTest test if local PG available; if not, report exact missing prerequisite and run an InMemory/mock-level test instead.
- Report schema changes, new fields, reuse/re-embed counts, and residual risks.

MUST NOT DO:
- Do not drop or rename existing columns.
- Do not introduce a new database engine or migration framework.
- Do not weaken existing dedup behavior.
- Do not edit retrieval eval thresholds, parser golden code, chatmsg, or core/memory.

CONTEXT:
- Current PgVectorStore.ensureSchema creates agentrt_knowledge_doc and agentrt_knowledge_chunk with content_hash dedup only.
- Current upsert dedups by (doc_id, content_hash); IngestionPipeline deletes whole doc only when options.allowOverwrite() is true.
- Reference pattern: LlamaIndex IngestionPipeline docstore_strategy UPSERTS_AND_DELETE, keyed on source_hash + parser_version + chunker_version + embedding_model_version.
```

**验收方式：**
- 有测试证明"改一个 chunk 只重算一个 embedding，删掉的 chunk 不留孤儿"。
- doc 表新增版本字段且 `ensureSchema` 对已存在库幂等（`ADD COLUMN IF NOT EXISTS`）。
- 未破坏现有 `content_hash` 去重行为。

---

## Wave 4D: 证据等级 + 引用契约

**本任务目标：** 补上老板七层路线图的"服务层（证据等级）"。让 `retrieve` 结果带上可核验的 citation 与 evidence grade，为后续 answer 合成提供 faithfulness 基础。

**负责人：** Flash 实施，Pro 审 contract 与 gate 阈值。

**涉及文件：**
- 可改：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/api/KnowledgePassage.java`（新增 citation/evidence 字段，保持向后兼容）
- 可改：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/retrieve/RetrievalPipeline.java`（填充 citation index / evidence grade）
- 可改：`agentrt-rag/src/test/java/com/winning/ihs/agentrt/rag/eval/**`（新增 evidence/citation gate 测试）

**前置条件：** Wave 2 acceptance matrix 完成。与 3B 改同一 retrieve 目录，需与 3B 排队或由同一 Flash 串行做 3B→4D。

**下发给 Flash 的提示词：**

```text
TASK: Add evidence grading and citation contract to AgentRT RAG retrieval results.

EXPECTED OUTCOME: Each retrieved passage carries a stable citation identifier and an evidence grade, so downstream answer synthesis can enforce that answers are grounded in retrieved passages.

REQUIRED TOOLS: Read, rg, apply_patch, lsp_diagnostics, Maven focused tests.

MUST DO:
- Start with a failing test asserting citation id is stable and evidence grade is computed deterministically from score/rank/source presence.
- Extend KnowledgePassage in a backward-compatible way: add fields (e.g., citationId, evidenceGrade) without removing existing fields id/docId/content/score/metadata/sourceUri.
- If Java record, provide a compact canonical constructor or a static factory so existing call sites keep compiling; verify all existing constructors/usages still compile via lsp_diagnostics.
- Define evidence grade as a small enum or graded score (e.g., HIGH/MEDIUM/LOW) with documented thresholds; thresholds require Pro rationale.
- Add a retrieval-side test that negative/noise queries yield low or empty evidence grade, not false HIGH.
- Reference pattern: LlamaIndex CitationQueryEngine numbered-source contract; do not import LlamaIndex, just mirror the contract shape.
- Run mvn -pl agentrt-rag -Dtest=RagEvalExtendedTest test and any new focused test.
- Report new fields, grade thresholds, affected call sites, and residual risks.

MUST NOT DO:
- Do not build an LLM answer-synthesis pipeline in this task (grading contract only).
- Do not remove or reorder existing KnowledgePassage fields.
- Do not weaken retrieval recall/MRR gates.
- Do not edit parser golden code, chatmsg, or core/memory.

CONTEXT:
- Current KnowledgePassage = record(id, docId, content, score, metadata, sourceUri).
- RetrievalPipeline already produces score and sourceUri; RRF path currently bypasses minScore filtering.
- Faithfulness/answer-relevancy full evaluation is a later step; this task only lands the evidence/citation contract and a deterministic grade gate.
```

**验收方式：**
- `KnowledgePassage` 新字段向后兼容，全模块 `lsp_diagnostics` 干净。
- 有测试证明 negative/noise query 不产出高 evidence grade。
- evidence grade 阈值有 Pro rationale。

---

## Wave 4E: 部署模式决策文档

**本任务目标：** 补上老板七层路线图的"部署模式（本地/服务器/混合）"。把代码里已隐含支持的部署组合写成一份决策文档，明确官方支持组合、依赖前提、降级行为。

**负责人：** Flash 起草，Pro 审。

**涉及文件：**
- 新建：`docs/plans/2026-07-08-agentrt-rag-stage-2-deployment-modes.md`
- 只读：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/autoconfigure/RagAutoConfiguration.java`
- 只读：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/config/RagProperties.java`
- 只读：`agentrt-rag/python-pipeline/server.py`、`agentrt-rag/python-pipeline/CONTRACT.md`

**前置条件：** Wave 2 acceptance matrix 完成。可随时并行，纯文档、只读代码。

**下发给 Flash 的提示词：**

```text
TASK: Document AgentRT RAG deployment modes (local / server / hybrid).

EXPECTED OUTCOME: Create docs/plans/2026-07-08-agentrt-rag-stage-2-deployment-modes.md describing supported deployment combinations, prerequisites, and degradation behavior, grounded in existing config and autoconfiguration.

REQUIRED TOOLS: Read, rg. No source edits.

MUST DO:
- Enumerate each pluggable dependency and its local vs remote options: embedding (BGE / Spring AI EmbeddingModel / mock), vector store (pgvector self-contained HikariCP vs shared agentrtDataSource), reranker (bge-reranker HTTP / noop), parser engines (PaddleOCR-VL pipeline local llama-server / Docling python / MinerU HTTP), vision cross-check, contextualizer/query-transform (needs ChatModel).
- Map each to the exact RagProperties key and RagAutoConfiguration condition that toggles it.
- Define at least three named deployment profiles: all-local, all-server (managed datasource + remote model services), hybrid (local pgvector + remote embedding/rerank).
- For each profile, state prerequisites and documented degradation (e.g., embedding unavailable -> BM25-only fallback; PDF parser unavailable -> fatal for PDF).
- Note which combinations are currently untested and should be marked Pro-decision.

MUST NOT DO:
- Do not implement new deployment code.
- Do not add UI or scripts.
- Do not use emoji.
- Do not recommend GraphRAG/OWL/SWRL.

CONTEXT:
- RagAutoConfiguration: store bean uses agentrtDataSource if present else self-contained HikariCP; BGE embedder lazy mode; parser engines gated by agentrt.rag.paddle-ocr-vl/docling/miner-u enabled flags with @Order priority.
- python-pipeline/server.py is the PaddleOCR-VL HTTP service (local llama-server backend).
```

**验收方式：**
- 文档列出全部可插拔依赖 + 对应 `RagProperties` key + `@Conditional` 条件。
- 至少三种命名部署 profile，各带前提与降级行为。
- 未测组合标为 Pro-decision。

---

## Wave 5: Final Pro Review + Release Gate

**本任务目标：** 汇总所有 Flash 输出，做最终质量门和 scope gate，给主 agent 一份可交付报告。

**负责人：** Pro only。

**涉及文件：**
- 读取：Wave 1-4 所有报告。
- 读取：`git diff --stat` 与相关 diff。
- 输出：`docs/plans/2026-07-08-agentrt-rag-stage-2-final-review.md`

**前置条件：** Wave 4A、4B、4C、4D、4E 完成。

**下发给 Pro 的提示词：**

```text
TASK: Final review AgentRT RAG Stage 2 industrialization outputs.

EXPECTED OUTCOME: Create docs/plans/2026-07-08-agentrt-rag-stage-2-final-review.md with approve/revise/block verdict.

REQUIRED TOOLS: Read, rg, git diff --stat, git diff, Maven verification commands.

MUST DO:
- Review all Wave 1-4 reports (including 4C incremental/versioning, 4D evidence/citation, 4E deployment modes).
- Run java -version and mvn -version.
- Run mvn -pl agentrt-rag test.
- Run focused gates for parser, retrieval, PG, real BGE when environment is available.
- If PG or BGE is unavailable, mark gate skipped with exact missing prerequisite.
- Verify Wave 4C added doc-level version columns without dropping/renaming existing columns, and orphan-cleanup has test evidence.
- Verify Wave 4D KnowledgePassage change is backward-compatible (all call sites compile) and negative queries do not yield HIGH evidence grade.
- Verify Wave 4E deployment-modes doc maps every pluggable dependency to its RagProperties key and RagAutoConfiguration condition.
- Check no GraphRAG, OWL/SWRL, core/memory rewrite, or chatmsg change appears.
- List changed files, tests run, pass/fail, skipped gates, threshold changes, residual risks.

MUST NOT DO:
- Do not approve if threshold changes lack rationale.
- Do not approve if forbidden boundaries changed.
- Do not amend commits or push.
- Do not hide failing tests.

CONTEXT:
- This is final Pro gate for Stage 2 industrialization planning/execution.
```

**验收方式：**
- Final review has one verdict: Approve, Revise, or Block.
- Every skipped gate has exact reason.
- Main agent can report status to user without re-reading worker logs.

---

## 并发顺序

| Wave | 可并发 | 下发对象 | 依赖 |
|---|---|---|---|
| 1 | 否 | Flash + Pro review | 无 |
| 2 | 否 | Pro | Wave 1 |
| 3A/3B/3C | 是 | 3 个 Flash 并行 | Wave 2 |
| 4C | 与 3C 串行同人 | 做完 3C 的 Flash 接着做 | Wave 3C（改同一 store/ingest 目录） |
| 4D | 与 3B 串行同人 | 做完 3B 的 Flash 接着做 | Wave 3B（改同一 retrieve 目录） |
| 4E | 是（纯文档只读） | 独立 Flash | Wave 2 |
| 4A/4B | 是 | 2 个 Flash 并行 | Wave 3A/3B/3C 全部完成 |
| 5 | 否 | Pro | Wave 4A/4B/4C/4D/4E 全部完成 |

> **文件冲突规避铁律：** 4C 与 3C 都写 `store/**` 和 `ingest/**`；4D 与 3B 都写 `retrieve/**`。所以 4C 不能和 3C 同时开两个 Flash，4D 不能和 3B 同时开两个 Flash——由同一个 Flash 串行完成（3C→4C、3B→4D），避免并发改同一文件产生合并冲突。4E 是纯文档只读代码，可全程并行。

---

## 汇报格式

每个 Flash 完成后向主 agent 汇报：

```text
SCOPE:
FILES_CHANGED:
TESTS_ADDED_OR_CHANGED:
COMMANDS_RUN:
RESULTS:
METRICS_CHANGED:
THRESHOLDS_CHANGED:
BOUNDARIES_TOUCHED:
BLOCKERS:
RECOMMENDED_PRO_DECISION: approve | revise | block
```

Pro 汇报格式：

```text
VERDICT: approve | revise | block
REASON:
EVIDENCE_COMMANDS:
PASSED_GATES:
FAILED_GATES:
SKIPPED_GATES_WITH_REASON:
THRESHOLD_DECISIONS:
BOUNDARY_DECISIONS:
REQUIRED_FIXES:
```

---

## 主 Agent 操作建议（含并发发送顺序）

1. 先把 **Wave 1** 发给 1 个 Flash，要求只读盘点。**同时**可把 **Wave 4E**（部署模式文档，纯只读）发给另一个 Flash——它只依赖 Wave 2 的验收口径，可提前起草，Wave 2 出来后微调。
2. Wave 1 完成后，把 baseline report 发给 **Pro** 做 **Wave 2** acceptance matrix。
3. Wave 2 通过后，同时发 **Wave 3A / 3B / 3C** 给三个 Flash。
4. **3B 的 Flash 做完 3B 接着做 4D；3C 的 Flash 做完 3C 接着做 4C**（同人串行，避免改同一目录冲突）。3A 的 Flash 完成后空闲，可去支援 4E 收尾或待命。
5. Wave 3A/3B/3C 三条线都完成后，同时发 **Wave 4A、4B** 给两个 Flash。
6. **Wave 4A/4B/4C/4D/4E 全部完成后**，只发 **Wave 5** 给 Pro。
7. 主 agent 最后只合并 Pro verdict，不让 Flash 自己宣布完成。

### 谁向谁汇报什么

- 每个 **Flash** 完成一个 Wave → 用下方"汇报格式"把 SCOPE/FILES_CHANGED/COMMANDS_RUN/RESULTS/BLOCKERS 交回 **主 agent（你/我）**。
- **主 agent** 收齐一个 Wave 的所有 Flash 报告 → 汇总后交给 **Pro** 审（Wave 2 acceptance matrix、threshold 变更、边界、Wave 5 final review）。
- **Pro** 只向 **主 agent** 出 verdict（approve/revise/block），不直接指挥 Flash。
- **主 agent** 向 **用户** 汇报：只报 Pro verdict + 关键 metrics + blockers，不转发全量 Flash 日志。

---

## QA Report

**质检时间：** 2026-07-08
**质检结果：** 通过

### 覆盖检查（2026-07-08 更新：补齐老板七层）
- 原始→MD（解析器+质量校验）：现有 parse golden baseline + Wave 3A gate。
- MD→抽取（规则+确定性+溯源）：现有 ParserEngine/block offset 溯源 + Wave 3C 可靠性门。
- 中间态→入库（格式+模型+分段策略）：Wave 3C ingestion/persistence 门。
- 服务层（查询理解+合成+证据等级）：Wave 3B 检索质量 + **Wave 4D 证据等级/引用契约**。
- 部署模式（本地/服务器/混合）：**Wave 4E 决策文档**。
- 质量评估（golden set+指标体系）：Wave 2 acceptance matrix + Wave 3A/3B gate。
- 版本管理（增量更新+三级联动）：**Wave 4C 增量索引 + 版本三级联动实现**。
- 七层已全部映射到具体 Wave，无静默丢弃。

### 零歧义检查
- 每个 Wave 都给出负责人、前置条件、允许文件、禁止项、提示词和验收方式。
- 每个 worker prompt 都包含 TASK、EXPECTED OUTCOME、REQUIRED TOOLS、MUST DO、MUST NOT DO、CONTEXT。
- 没有使用 TBD、根据需要、类似地实现、处理错误等未落地指令。

### 命令检查
- 所有 Maven 命令从项目根 `/Users/yyy/Work/ws/ihs_agtjava` 执行。
- PG 和 Real BGE gate 明确允许因环境缺失跳过，但必须写明前提缺失。

### 依赖顺序检查
- Wave 3A/3B/3C 依赖 acceptance matrix。
- Wave 4C 依赖并串行于 3C（同改 store/ingest）；4D 依赖并串行于 3B（同改 retrieve）；4E 纯文档可提前并行。
- Wave 4A/4B 依赖三条质量线（3A/3B/3C）完成。
- Wave 5 只由 Pro 执行，依赖 4A/4B/4C/4D/4E 全部报告。

### 文件冲突检查
- 4C 与 3C 均写 `store/**`、`ingest/**` → 强制同人串行，禁止并发。
- 4D 与 3B 均写 `retrieve/**` → 强制同人串行，禁止并发。
- 4E 只读代码 + 只写自己的文档 → 无冲突，可全程并行。

### 交付说明
本计划可直接下发执行。Flash 负责并行施工和报告，Pro 负责 acceptance matrix、threshold 审核、边界审核和最终 release gate。
