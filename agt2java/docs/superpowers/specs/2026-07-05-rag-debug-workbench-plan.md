# RAG Debug Workbench · 规划与开发文档

> 日期：2026-07-05  
> 状态：规划版，待评审  
> 面向：PM / 管理者 / 前端 / 后端 / RAG 内核施工  
> 关联：[RAG 真实全流程交付计划](./2026-07-01-rag-real-flow-delivery-plan.md) | [文档处理增强计划](./2026-07-02-document-parsing-enhancement-design.md)

## 0. 管理结论

当前 RAG 主链路已经跑通：上传、解析、分块、入库、召回均可工作。下一阶段不要急着把所有能力塞进正式前端，也不要只靠后端日志和 curl 调试。

建议新增一个独立 Vue 调试台：`RAG Debug Workbench`。它不是正式产品页面，而是用于研发、评估、对齐管理层判断的全链路可观察工具。目标是把 RAG 每个环节摊开，能看到原文、解析产物、chunk、embedding/keyword 召回、rerank、冲突、回答证据和评估指标。

核心价值：

1. 让“信息损失”“噪音”“冲突”“召回差”从争论变成可定位的问题。
2. 让后端内核调优有统一观察面，不被正式前端交互拖慢。
3. Vue 组件按可迁移方式开发，后续成熟模块再接入现有 `frontend` 正式页面。
4. 支撑医疗知识库差异化：证据可追溯、版本冲突可见、claim 级验证可评估。

## 1. 产品定位

一句话：

```text
RAG Debug Workbench 是医疗知识库全链路质量实验台，用于定位解析、分块、召回、冲突和回答证据问题。
```

它解决的问题不是“给用户一个漂亮知识库页面”，而是研发期最关键的 5 个问题：

1. 原始文档到解析产物有没有丢信息。
2. chunk 是否切坏了医学语义，例如剂量和适应症分离。
3. 检索为什么召回这些片段，dense/BM25/rerank 各自贡献是什么。
4. 多版本指南、同义药名、不同人群条件是否产生冲突。
5. 最终回答中的每个医学结论是否有证据支持。

## 2. 范围边界

### 2.1 本期要做

1. 独立 Vue 页面，挂在 `frontend` 内部调试路由，避免改 `chatmsg`。
2. 全链路 Pipeline 可视化：上传 → 解析 → 清洗 → 分块 → 索引 → 检索 → rerank → 冲突 → 回答验证。
3. 每个环节都能查看输入、输出、耗时、状态、错误、可调参数。
4. 支持保存调试 run，便于复现和对比。
5. 支持人工标注检索结果，沉淀 eval golden set。
6. 支持医疗版本冲突样例调试，作为差异化核心验证入口。

### 2.2 本期不做

1. 不重写正式知识库页面。
2. 不改 `chatmsg` 代码。
3. 不直接上 Neo4j/GraphRAG，先把文本证据链和冲突闭环跑通。
4. 不做入库前“意图审核删除知识”的主流程，只做低风险清洗、去重和可禁用标记。
5. 不做复杂权限、多租户、云端对象存储管理界面。

## 3. 总体架构

```text
frontend/src/components/rag-debug/
  RagDebugWorkbench.vue
  pipeline/
  document/
  chunk/
  retrieval/
  conflict/
  answer/
  eval/

frontend/src/api/ragDebugApi.ts
  → /api/rag-debug/*
  → 后端只做调试编排，不复制 RAG 内核逻辑

agt2java backend
  RagDebugController
  RagDebugService
  复用现有 RagService / Reader / Chunker / Retriever / Reranker

storage
  原始文件快照
  parsed.md / chunks.jsonl
  sqlite/pgvector 元数据
  debug_runs / eval_cases
```

原则：调试台只编排和展示，不 fork 一套 RAG。所有核心能力仍从内核服务取结果。

## 4. 信息架构

页面采用工作台布局，不做营销式页面。

```text
RAG Debug Workbench
├── Overview 全链路概览
├── Documents 文档解析
├── Chunks 分块调试
├── Retrieval 检索调试
├── Conflict 冲突检测
├── Answer Check 回答验证
├── Eval Set 评估集
└── Settings 运行配置
```

顶部显示当前 run：`run_id`、知识库、文档、query、处理状态、总耗时。左侧是环节导航，中间是主视图，右侧是证据/错误/指标抽屉。

## 5. 模块设计

### 5.1 Overview 全链路概览

目标：一屏看到当前 RAG run 卡在哪、慢在哪、错在哪。

组件：

1. `PipelineTimeline`：显示 upload、parse、clean、chunk、embed、index、retrieve、rerank、conflict、answer_check。
2. `StageStatusCard`：每阶段状态、耗时、输入大小、输出数量、错误。
3. `RunSummaryPanel`：文档数、chunk 数、召回数、冲突数、unsupported claim 数。
4. `IssueList`：自动聚合问题，例如解析为空、chunk 过短、rerank 降级、召回无命中。

验收：打开调试台后，不读日志即可知道当前链路是否正常。

### 5.2 Documents 文档解析

目标：验证原始文件到中间产物的质量。

功能：

1. 上传文件或选择已入库文档。
2. 显示原始文件 metadata：文件名、hash、格式、大小、来源路径、导入模式、上传时间。
3. 显示解析产物：`parsed.md`、结构树、页码、标题、表格、图片 OCR、解析方法。
4. 对比视图：原始预览 / Markdown / 清洗文本。
5. 问题标记：乱码、空段、表格丢失、页眉页脚重复、OCR 低置信度。

关键设计：原始文件必须保留快照。默认导入模式是复制到管理目录，不用用户桌面路径作为唯一来源。

验收：能解释某个召回失败是不是解析阶段已经丢了信息。

### 5.3 Chunks 分块调试

目标：验证 chunk 是否保留医学语义边界。

功能：

1. chunk 列表：序号、字符数、token 估算、页码、标题路径、start/end、metadata。
2. chunk 详情：原文上下文、前后 chunk、parent chunk、small-to-big 扩展范围。
3. 参数预览：chunk size、overlap、strategy、parent size、child size。
4. 风险标记：过短、过长、表格被切断、剂量与适应症分离、标题上下文缺失。
5. 一键重新预览，不直接入库；确认后再 reparse/reindex。

验收：能通过页面证明“切块策略导致召回差”或“切块不是问题”。

### 5.4 Retrieval 检索调试

目标：把召回从黑盒变成分阶段可解释。

功能：

1. 输入 query，选择知识库/集合/文档范围。
2. 参数：topK、minScore、mode、是否 BM25、是否 rerank、是否 small-to-big。
3. 三列对比：Dense、BM25/Hybrid、Rerank。
4. 每条结果显示 score、rank、文档、版本、页码、chunk 内容、match reason。
5. 人工标注：相关、不相关、部分相关、冲突、过旧、缺上下文。
6. 自动指标：recall@k、MRR、命中目标文档、延迟、降级信息。

验收：CMB-Clin query 能直接在页面跑，看到各策略差异和失败样例。

### 5.5 Conflict 冲突检测

目标：验证医疗知识库差异化能力。

功能：

1. 从召回结果中抽取 claim：实体、属性、值、条件、来源。
2. 聚合同一问题下的候选 claim。
3. 检测冲突类型：版本冲突、剂量冲突、适应症冲突、人群条件冲突、证据等级冲突。
4. 显示 conflict set：旧版/新版来源、发布日期、生效日期、权威级别、是否金标准。
5. 策略试算：最新优先、金标准优先、人工 pin、显式列出冲突。
6. 输出安全回答草稿：不强行合并互斥结论。

第一版不需要 SAT solver。先做 LLM/规则混合的 claim 抽取 + 冲突可视化，后续再评估神经符号方案。

验收：奥希替尼 2023/2025 剂量冲突样例必须可见、可解释、可复现。

### 5.6 Answer Check 回答验证

目标：验证最终答案是否被证据支持。

功能：

1. 输入 query 和候选回答。
2. 自动拆 atomic claims。
3. 每条 claim 绑定支持证据 chunk。
4. 标记 supported、unsupported、contradicted、outdated、needs_human_review。
5. 输出回答级诊断：faithfulness、under-evidence、contradiction、safety-critical risk。

验收：不是只看回答像不像，而是能看到每句话有没有证据。

### 5.7 Eval Set 评估集

目标：沉淀可重复评估，不靠感觉。

功能：

1. 保存 query、期望文档、期望 chunk、期望 claim、备注。
2. 从 Retrieval 标注结果一键加入评估集。
3. 批量运行 eval。
4. 输出 metrics：recall@3、recall@5、MRR、nDCG、误召回率、冲突识别率、平均延迟。
5. 导出 JSON/CSV/Markdown 报告。

验收：每次改 chunk/retriever/rerank 后能跑同一批 query 对比。

### 5.8 Settings 运行配置

目标：调参可见，不通过改配置文件猜。

内容：

1. Reader：Tika/PDFBox/JSoup/OCR 开关和版本。
2. Chunker：size、overlap、strategy、parent-child。
3. Embedder：模型、维度、batch、状态。
4. Retriever：dense/BM25/hybrid/RRF 参数。
5. Reranker：模型、topN、超时、降级策略。
6. Conflict：claim 抽取模型、冲突策略、版本优先级。

第一版可以只读展示，第二版再支持局部调参。

## 6. API 契约草案

所有接口走 `/api/rag-debug/*`，避免污染正式 `/api/knowledge/*` 语义。

```text
POST /api/rag-debug/runs
GET  /api/rag-debug/runs/{runId}
GET  /api/rag-debug/runs/{runId}/timeline

POST /api/rag-debug/documents/upload
GET  /api/rag-debug/documents/{documentId}/parsed
GET  /api/rag-debug/documents/{documentId}/issues

POST /api/rag-debug/chunks/preview
GET  /api/rag-debug/documents/{documentId}/chunks
POST /api/rag-debug/documents/{documentId}/reindex

POST /api/rag-debug/retrieval/test
POST /api/rag-debug/retrieval/label

POST /api/rag-debug/conflicts/analyze
GET  /api/rag-debug/conflicts/{conflictId}

POST /api/rag-debug/answers/check

GET  /api/rag-debug/eval/cases
POST /api/rag-debug/eval/cases
POST /api/rag-debug/eval/runs
GET  /api/rag-debug/eval/runs/{evalRunId}
```

后端 DTO 必须带 `trace_id`、`stage`、`duration_ms`、`warnings`、`errors`，前端统一展示。

## 7. 数据模型草案

```text
rag_debug_run
  id
  workspace_id
  knowledge_base_id
  document_id
  query
  status
  started_at
  finished_at
  summary_json

rag_debug_stage
  id
  run_id
  stage
  status
  input_ref
  output_ref
  duration_ms
  warnings_json
  errors_json

rag_eval_case
  id
  query
  expected_document_ids
  expected_chunk_ids
  expected_claims_json
  tags
  notes

rag_retrieval_label
  id
  query
  chunk_id
  label
  reason
  created_at
```

第一版可以直接复用现有数据库；如果没有 migration 时间，可以先以内存/JSON 文件保存 debug run，但 eval case 必须尽快持久化。

## 8. 前端开发结构

推荐放在现有 `frontend` 下，复用 Vue 3、Vite、Pinia、Element Plus、lucide-vue-next。

```text
frontend/src/api/ragDebugApi.ts
frontend/src/types/ragDebug.ts
frontend/src/components/rag-debug/
  RagDebugWorkbench.vue
  RagDebugShell.vue
  pipeline/PipelineTimeline.vue
  pipeline/StageStatusCard.vue
  document/DocumentParsePanel.vue
  document/ParsedMarkdownViewer.vue
  chunk/ChunkPreviewPanel.vue
  chunk/ChunkList.vue
  retrieval/RetrievalComparePanel.vue
  retrieval/RetrievalResultCard.vue
  conflict/ConflictSetPanel.vue
  answer/AnswerCheckPanel.vue
  eval/EvalCaseTable.vue
  settings/RagDebugSettings.vue
frontend/src/composables/useRagDebugRun.ts
frontend/src/composables/useRagDebugRetrieval.ts
```

组件开发规则：

1. 调试台组件不得依赖正式页面的复杂状态。
2. API 层集中在 `ragDebugApi.ts`，便于后续迁移。
3. 展示组件和数据请求分离，后续可迁到正式知识库页面。
4. 所有状态必须有 loading、empty、error、degraded 四种展示。
5. 不用卡片堆卡片；工作台用紧凑面板、表格、分栏和抽屉。

## 9. 后端开发原则

1. `RagDebugController` 只暴露调试接口。
2. `RagDebugService` 只编排现有内核，不复制 chunk/retrieval/rerank 逻辑。
3. 每个 stage 输出标准 `DebugStageResult`。
4. debug 接口必须能返回中间产物引用，不只返回最终答案。
5. 错误要分层：parse_error、chunk_error、embed_error、index_error、retrieve_error、rerank_error、conflict_error。

## 10. 测试与验收

### 10.1 单模块验收

1. 上传 MD/TXT/PDF/HTML，各自产生 parsed markdown 和 chunks。
2. chunk preview 调整参数后，chunk 数量和边界可见变化。
3. 同一 query 可以看到 Dense/Hybrid/Rerank 三类结果。
4. 标注结果能保存到 eval case。
5. 冲突样例能生成 conflict set。
6. 回答验证能标记 unsupported claim。

### 10.2 端到端验收

```text
上传 NCCN 2023 + NCCN 2025 两份指南
  → 解析产物可查看
  → chunk 列表可查看
  → query: 奥希替尼用多少
  → 召回两版相关片段
  → conflict set 标记剂量冲突
  → 回答草稿显式列出来源和版本
  → 保存为 eval case
```

### 10.3 指标验收

首批 CMB-Clin query：

1. recall@3 不低于当前基线。
2. MRR 不低于当前基线。
3. 零误匹配继续保持。
4. 每个失败样例可归因到 parse/chunk/retrieve/rerank/conflict/answer。
5. 单 query 调试链路 p95 延迟有记录，不要求第一版极致优化。

## 11. 分期排期

### Phase 0：设计与接口对齐，0.5 天

1. 确认调试台挂载路由，例如 `/rag-debug`。
2. 确认后端调试接口前缀 `/api/rag-debug/*`。
3. 确认第一批测试文档和 query。
4. 确认哪些接口已有，哪些需要补。

### Phase 1：前端骨架 + mock 数据，1 天

1. 新增工作台路由和 shell。
2. 做 PipelineTimeline、StageStatusCard、RunSummaryPanel。
3. 用 mock run 展示全链路。
4. 确认 UI 信息密度和组件边界。

### Phase 2：接真实文档解析和 chunk，1-2 天

1. 接文档上传/选择。
2. 接 parsed markdown 展示。
3. 接 chunk list 和 chunk detail。
4. 接 chunk preview。

### Phase 3：接真实检索调试，1-2 天

1. 接 retrieval test。
2. 展示 Dense/Hybrid/Rerank 对比。
3. 支持人工标注。
4. 保存 eval case。

### Phase 4：冲突与回答验证 MVP，2-3 天

1. 实现最小 claim 抽取接口。
2. 实现 conflict set 可视化。
3. 实现 answer check 基础版。
4. 跑奥希替尼版本冲突样例。

### Phase 5：评估报告和正式页面迁移，2 天

1. 批量 eval run。
2. 导出 Markdown/JSON 报告。
3. 选择成熟组件迁移到正式知识库页面。
4. 保留调试台作为研发工具。

## 12. 风险与处理

| 风险 | 影响 | 处理 |
|---|---|---|
| 调试台做成第二套产品前端 | 拖慢主线 | 明确只做研发工作台，功能成熟再迁移 |
| 后端复制 RAG 逻辑 | 内核分叉 | debug service 只编排现有 RagService |
| 冲突检测第一版过重 | 排期失控 | 先做 claim 可视化和规则/LLM 混合，SAT solver 后置 |
| 指标看起来下降 | 团队误判 | 调试台目标是暴露问题，不是遮掩问题 |
| 正式前端迁移困难 | 重复劳动 | 组件从第一天按可迁移边界设计 |

## 13. 给管理者的汇报口径

```text
知识库主链路已经跑通，但下一步要解决的是质量可解释和医疗场景差异化。我们会先做一个独立 Vue 调试台，把上传、解析、分块、召回、重排、冲突、回答验证全链路可视化。这个调试台不替代正式前端，主要用于打磨 RAG 内核和沉淀评估集。等模块稳定后，再把成熟组件迁移到正式知识库页面。
```

## 14. 开工顺序

第一批施工只做 4 件事：

1. 新建 `/rag-debug` 页面骨架。
2. mock 全链路 timeline 和 stage cards。
3. 接真实文档 parsed markdown + chunk list。
4. 接真实 retrieval test 三列对比。

冲突检测、answer check、eval report 是第二批，不阻塞调试台先跑起来。

## 15. 开发任务清单

### 15.1 前端任务

| # | 任务 | 文件 | 验收 |
|---:|---|---|---|
| F-01 | 新增调试台路由 | `frontend/src/router/index.ts` | 浏览器可访问 `/rag-debug` |
| F-02 | 新增 API 封装 | `frontend/src/api/ragDebugApi.ts` | 所有调试接口集中导出，调用方不拼 URL |
| F-03 | 新增类型定义 | `frontend/src/types/ragDebug.ts` | Run、Stage、Document、Chunk、RetrievalResult、ConflictSet 类型完整 |
| F-04 | 工作台 Shell | `RagDebugWorkbench.vue` / `RagDebugShell.vue` | 左侧模块导航、顶部 run 状态、中间主视图 |
| F-05 | Pipeline 时间线 | `pipeline/PipelineTimeline.vue` | 10 个 stage 状态、耗时、错误可见 |
| F-06 | Stage 卡片 | `pipeline/StageStatusCard.vue` | 每阶段输入/输出/耗时/warnings/errors 可见 |
| F-07 | 文档解析面板 | `document/DocumentParsePanel.vue` | 上传/选择文档后能看到 metadata 和解析状态 |
| F-08 | Markdown Viewer | `document/ParsedMarkdownViewer.vue` | parsed markdown 可读，长文档不卡死，有空态/错误态 |
| F-09 | Chunk 列表 | `chunk/ChunkList.vue` | chunk 序号、长度、页码、标题路径、metadata 可见 |
| F-10 | Chunk 预览 | `chunk/ChunkPreviewPanel.vue` | 调 chunk 参数后可预览，不直接入库 |
| F-11 | 检索对比 | `retrieval/RetrievalComparePanel.vue` | Dense/Hybrid/Rerank 三列对比 |
| F-12 | 结果卡片 | `retrieval/RetrievalResultCard.vue` | score、rank、来源、内容、标签按钮可见 |
| F-13 | 冲突面板 | `conflict/ConflictSetPanel.vue` | conflict set 以来源版本和 claim 对照展示 |
| F-14 | 回答验证面板 | `answer/AnswerCheckPanel.vue` | 每个 claim 的证据和 verdict 可见 |
| F-15 | Eval 表 | `eval/EvalCaseTable.vue` | 可新增、查看、运行 query 集 |
| F-16 | 设置页 | `settings/RagDebugSettings.vue` | 展示 reader/chunker/embedder/retriever/reranker 当前配置 |

### 15.2 后端任务

| # | 任务 | 文件/模块 | 验收 |
|---:|---|---|---|
| B-01 | 新增 Controller | `RagDebugController` | `/api/rag-debug/health` 返回服务状态 |
| B-02 | 新增 Service | `RagDebugService` | 只编排现有 RAG 内核，不复制算法 |
| B-03 | 标准返回结构 | `DebugRunResponse` / `DebugStageResult` | 每个接口都有 trace_id、duration_ms、warnings、errors |
| B-04 | Run 查询 | `GET /runs/{runId}` | 返回 run 摘要和 stage 列表 |
| B-05 | 文档上传调试 | `POST /documents/upload` | 返回 document_id、file_hash、parse_status |
| B-06 | Parsed 查询 | `GET /documents/{id}/parsed` | 返回 parsed markdown、metadata、issue list |
| B-07 | Chunk 查询 | `GET /documents/{id}/chunks` | 返回 chunks、parent/child 关系、统计 |
| B-08 | Chunk 预览 | `POST /chunks/preview` | 参数变化能返回不同 chunk 边界 |
| B-09 | 检索测试 | `POST /retrieval/test` | 返回 dense/hybrid/rerank 分阶段结果 |
| B-10 | 标注保存 | `POST /retrieval/label` | label 持久化或写入临时 eval store |
| B-11 | 冲突分析 MVP | `POST /conflicts/analyze` | 输入 query + results，输出 conflict set |
| B-12 | 回答验证 MVP | `POST /answers/check` | 输出 atomic claims + verdict |
| B-13 | Eval case | `/eval/cases` | 支持保存和列表查询 |
| B-14 | Eval run | `/eval/runs` | 批量运行并输出 recall@k/MRR |

### 15.3 联调任务

| # | 场景 | 验收 |
|---:|---|---|
| I-01 | 空库访问 `/rag-debug` | 不报错，显示空态和下一步动作 |
| I-02 | 上传正常 MD | timeline 走到 indexed，chunk > 0 |
| I-03 | 上传无效 PDF | parse_error 可见，不显示成无结果 |
| I-04 | 调 chunk size | chunk 数量变化，原入库数据不被覆盖 |
| I-05 | 查询单文档问题 | Dense/Hybrid/Rerank 至少一列命中 |
| I-06 | 查询无关问题 | 明确显示无命中，不伪造答案 |
| I-07 | 标注相关结果 | eval case 可复用 |
| I-08 | 两版指南冲突 | conflict set 可见，答案不强行合并 |
| I-09 | rerank 不可用 | 页面显示 degraded，不阻断 dense/hybrid 结果 |
| I-10 | 后端异常 | 错误横幅显示 stage 和 error code |

### 15.4 第一批测试数据

| 类型 | 样例 | 用途 |
|---|---|---|
| Markdown | 人工写的小指南片段 | 验证解析和 chunk 基线 |
| PDF | 小型文本 PDF | 验证 PDFBox/Tika 路径 |
| HTML | 含标题/列表/表格的富文本 | 验证 JSoup 结构保留 |
| 冲突样例 | NCCN 2023/2025 奥希替尼剂量片段 | 验证 conflict set |
| CMB-Clin query | 当前 214 文档评估集 | 验证 recall@3/MRR |

### 15.5 第一版完成定义

第一版不要求所有医疗智能能力完善，但必须满足：

1. 浏览器能打开 `/rag-debug`。
2. 能上传或选择文档，并看到 parsed markdown。
3. 能看到 chunk 列表和 chunk 统计。
4. 能输入 query，看 Dense/Hybrid/Rerank 分阶段结果。
5. 能人工标注一条检索结果并保存为 eval case。
6. 能用 mock 或最小真实接口展示一个 conflict set。
7. 所有主要错误态都能在页面显示，不需要查后端日志才知道失败原因。
