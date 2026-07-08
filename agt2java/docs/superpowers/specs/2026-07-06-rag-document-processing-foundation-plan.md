# RAG 文档处理地基阶段 · 调研结论与施工规划

> 日期：2026-07-06  
> 状态：阶段规划，待施工  
> 面向：管理者 / 施工队 / 后端 / 前端 / RAG 内核  
> 关联：[RAG Debug Workbench](./2026-07-05-rag-debug-workbench-plan.md) | [文档处理增强](./2026-07-02-document-parsing-enhancement-design.md) | [RAG 真实全流程交付计划](./2026-07-01-rag-real-flow-delivery-plan.md)

## 0. 管理结论

本阶段只做一件事：把文档处理解析地基打牢。

当前系统已经跑通了 RAG 主链路：上传、解析、切块、入库、召回都能工作。但这个链路主要适合 Markdown、HTML、纯文本这类天然结构清晰的内容。现在输入材料以 PDF 为主，风险从“能不能召回”前移到了“解析出来的东西能不能当知识”。如果 PDF 解析阶段已经产生乱码、断表、页眉页脚污染、扫描件空文本、页码丢失、标题层级丢失，后续 chunk、embedding、BM25、rerank 都是在脏材料上做补救。

所以本阶段不继续扩展 Agentic RAG、GraphRAG、复杂医学抽取、回答合成。先完成文档处理闭环：

```text
原始文件
  -> 解析器
  -> 统一中间态
  -> 质量门禁
  -> 干净 block
  -> 可入库 Markdown / chunk 输入
```

核心原则：不是少存，而是分层存。

1. 原始文件全量保留。
2. 解析产物全量留痕。
3. 结构块全量保存质量标记。
4. 只有通过质量门禁的 block 进入检索索引。
5. 低质量内容可以存档、展示、复核，但不能默认污染召回。

一句话口径：

```text
RAG 不是把垃圾丢进去后赌召回能筛掉，而是先把垃圾识别出来、标记出来、拦在检索索引之外。
```

## 1. 当前代码基线

### 1.1 已有能力

当前代码中已经存在完整的 RAG 主链路：

```text
frontend upload
  -> backend /api/knowledge/upload-file
  -> RagService.ingest
  -> IngestionPipeline
  -> ReaderRegistry
  -> ParsedDocument
  -> FixedSizeChunker
  -> Embedder
  -> PgVectorStore
```

关键文件：

| 文件 | 现状 |
|---|---|
| `backend/src/main/java/com/winning/ihs/agentic/modules/knowledge/KnowledgeManagementService.java` | multipart 文件上传，生成 `DocumentSource`，调用 `RagService.ingest` |
| `agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/ingest/IngestionPipeline.java` | 解析、chunk、contextualize、医学实体 tag、embedding、upsert |
| `agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/ingest/ReaderRegistry.java` | MIME -> Reader 可插拔注册 |
| `agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/spi/ParsedDocument.java` | 当前统一解析结果，仅 `title/content/metadata/sourceUri` |
| `agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/ingest/PdfDocumentReader.java` | PDFBox 提取文本，带简单表格启发 |
| `agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/ingest/FixedSizeChunker.java` | 按 Markdown 标题和固定长度切块 |
| `agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/store/KnowledgeMapper.java` | 文档表、chunk 表、metadata JSONB、pgvector |
| `frontend/src/components/rag-debug/*` | Debug Workbench 前端雏形，部分接口仍 mock fallback |

### 1.2 当前缺口

当前 `ParsedDocument` 只有一坨内容和 metadata，不足以承载 PDF 质量治理：

1. 没有 block 级结构：无法区分标题、段落、表格、图片、公式、页眉页脚。
2. 没有页码和坐标作为一等信息：无法解释 citation，也无法定位原文。
3. 没有解析质量报告：无法判断某个文档是否适合进入索引。
4. 没有解析器对比能力：无法评估 PDFBox、MinerU、Docling、PaddleOCR-VL 谁更适合某类文档。
5. 没有入库前质量门禁：低质量内容默认有机会进入 embedding/BM25。
6. Debug Workbench 前端已有方向，但真实后端 parsed/chunk/quality 接口不足。

## 2. 调研结论

### 2.1 为什么只先做文档解析

外部 2026 RAG 文章和主流开源项目结论一致：企业级 RAG 不等于向量库加 chat。真正成本集中在文档接入、权限、解析、chunk、hybrid retrieval、rerank、citation、eval、observability。

其中 PDF 场景下最前置、最容易污染全链路的是文档解析。解析不稳，后续做复杂召回、图谱、Agent 都是在污染数据上叠复杂度。

RAGFlow 在 2025 年终复盘里把企业 RAG 的数据处理类比为 PTI：Parse、Transform、Index。Parse 是 unstructured data 的 Extract 阶段，决定原始材料能不能进入后续语义增强和索引。

本项目当前输入以 PDF 为主，所以第一阶段只做 Parse 与入库前质量门禁。

### 2.2 仓库调研分层

| 仓库 | 类型 | 是否 clone 深读 | 本阶段价值 |
|---|---|---:|---|
| `Tencent/WeKnora` | 企业知识平台 | 是 | 文档解析 trace、`process_config`、batch reparse、PaddleOCR-VL/MinerU/OpenDataLoader、Langfuse tracing |
| `infiniflow/ragflow` | 企业 RAG 引擎 | 是 | deep document understanding、template chunking、chunk 可视化、grounded citation、DeepDoc parser |
| `opendatalab/MinerU` | PDF 解析器 | 是 | PDF -> Markdown/JSON/content_list，OCR、表格、公式、reading order、layout 可视化 |
| `docling-project/docling` | 文档解析器 | 是 | `DoclingDocument` 统一表示，Markdown/JSON 导出，bbox/provenance/table/picture |
| `HKUDS/RAG-Anything` | 多模态 RAG 编排 | 是 | `content_list` 标准，text/image/table/equation/page_idx，外部解析结果 direct insertion |
| `nageoffer/ragent` | Java Agentic RAG | 是 | Java/Spring 工程分层，parser、block-aware chunk、ingestion DAG、trace、多路检索 |
| `HKUDS/LightRAG` | Graph + Vector RAG | 后续读文档 | 图谱和 local/global/hybrid/mix 查询，非本阶段主线 |
| `raga-ai-hub/RagaAI-Catalyst` | 评估/trace 平台 | 后续读文档 | eval、trace、guardrail，非解析地基主线 |
| `Shubhamsaboo/awesome-llm-apps` | 示例集合 | 只搜索 | cookbook，不作为架构参考 |
| `Dify` | 产品化 RAG 平台 | 只读核心文档 | process rule、segment 管理、hierarchical chunking 产品形态 |
| `LlamaIndex` | RAG 框架 | 只读文档 | Document -> Node -> NodeParser 抽象参考 |
| `Haystack` | Pipeline 框架 | 只读文档 | pipeline DAG 参考 |

### 2.3 关键可迁移设计

#### WeKnora

重点借鉴：

1. `process_config`：每次上传可覆盖解析器和 chunk 配置，不被全局配置锁死。
2. batch reparse：解析策略变化后可批量重跑文档。
3. document parsing trace timeline：文档解析阶段形成 span tree，支持停止、重试、追踪。
4. PaddleOCR-VL 自建和云 API 双路径：扫描件和复杂 PDF 不硬塞 Java 本地解析。
5. Langfuse tracing：解析、RAG、Agent 链路都能追踪。

#### RAGFlow

重点借鉴：

1. `quality in, quality out`：文档理解是 RAG 质量核心。
2. DeepDoc：复杂 PDF、表格、扫描件需要专门解析能力。
3. template-based chunking：不同文档类型不应该一套固定 chunk 规则。
4. chunk 可视化和人工干预：入库前能看、能调、能解释。
5. grounded citation：答案必须绑定可追踪证据。

#### MinerU

重点借鉴：

1. 输出 Markdown 和 JSON。
2. 支持 OCR、表格、公式、图片、reading order。
3. 支持 `content_list` 作为结构化中间态。
4. CLI/API 都适合接入 Java 服务外部解析器。

#### Docling

重点借鉴：

1. `DoclingDocument` 是更长期稳定的统一文档表示参考。
2. 支持 `export_to_markdown()` 和 `export_to_dict()`。
3. 对 PDF layout、reading order、table、picture、bbox、provenance 支持清晰。

#### RAG-Anything

重点借鉴：

1. `content_list` 可直接插入 RAG，而不强依赖某个解析器。
2. 标准 item 类型：`text`、`image`、`table`、`equation`、`generic`。
3. 每个 item 带 `page_idx`，适合 citation 和 Debug Workbench。
4. 多模态内容先转文本描述进入索引，原始 asset 保留。

#### Ragent

重点借鉴：

1. Java 侧 parser -> block -> chunk -> vector 的工程分层。
2. block-aware chunk：表格、标题、段落不再纯固定长度切。
3. ingestion pipeline 节点化，节点有状态、日志、耗时、错误。
4. trace AOP 和模型路由/熔断等生产化能力。

## 3. 阶段目标

### 3.1 总目标

建立文档处理解析地基，使任意进入 RAG 的文档先变成可检查、可质检、可回放、可分块的统一中间态，并确保默认进入检索索引的是干净、高质量、可溯源的内容。

### 3.2 本阶段完成后必须具备

1. 支持 PDF 主链路解析器对比：当前 PDFBox、MinerU、Docling，PaddleOCR-VL 作为扫描件路线预留。
2. 每个文档生成统一解析产物：`parsed.md`、`blocks/content_list`、`quality.json`、`assets/`。
3. 每个 block 至少有类型、页码、文本、质量状态、来源解析器、可选 bbox。
4. 入库前质量门禁能决定 block 是否进入检索索引。
5. Debug Workbench 能展示解析产物、结构块、质量问题、门禁结果。
6. 支持 reparse：同一文档可用不同 parser 或 process_config 重新解析。
7. 解析失败、部分失败、降级路径有明确状态和错误信息。

### 3.3 本阶段不做

1. 不做完整 GraphRAG。
2. 不做复杂医学实体关系图谱。
3. 不做回答合成和 claim 级医学验证。
4. 不重写现有检索管线。
5. 不改 `chatmsg`。
6. 不引入 LightRAG/RAG-Anything 作为运行时主框架。
7. 不把所有低质量内容物理删除；只控制是否进入检索索引。

## 4. 目标架构

```text
Upload File
  |
  v
OriginalFileStore
  - raw file
  - file hash
  - file metadata
  |
  v
ParserEngineRegistry
  - pdfbox
  - mineru
  - docling
  - paddleocr_vl (reserved)
  |
  v
ParsedArtifact
  - parsed.md
  - blocks.jsonl / content_list.json
  - quality.json
  - assets/
  |
  v
QualityGate
  - accepted blocks
  - rejected blocks
  - degraded blocks
  |
  v
ChunkInput
  - clean markdown
  - block metadata
  |
  v
Existing IngestionPipeline
  - chunk
  - embed
  - BM25 tokens
  - pgvector upsert
```

## 5. 中间态定义

### 5.1 文件产物

每个文档解析后生成一个 artifact 目录：

```text
.run/data/rag-artifacts/{docId}/
  original/{filename}
  parsed.md
  blocks.jsonl
  content_list.json
  quality.json
  assets/
  parser-report.json
```

如现有运行目录不适合直接使用，可挂到 `agt2java/.run/data` 或 `agentrt-rag` 由配置决定，但目录结构必须稳定。

### 5.2 ParsedArtifact

内部建议新增概念 `ParsedArtifact`，不要求第一步立刻替换 `ParsedDocument`。`ParsedDocument.content` 仍可承载入库 Markdown，artifact 作为增强产物和调试产物存在。

```json
{
  "docId": "ui-xxxx",
  "title": "xxx.pdf",
  "sourceUri": "_origin:xxx.pdf",
  "format": "pdf",
  "parser": "mineru",
  "parserVersion": "x.y.z",
  "fileHash": "sha256:...",
  "pageCount": 12,
  "parsedMarkdownPath": ".../parsed.md",
  "blocksPath": ".../blocks.jsonl",
  "contentListPath": ".../content_list.json",
  "qualityReportPath": ".../quality.json",
  "status": "success|partial|failed",
  "qualityScore": 0.86
}
```

### 5.3 Block

`Block` 是文档处理地基阶段最重要的内部单元。

```json
{
  "id": "docId:block:000001",
  "type": "heading|text|table|image|equation|footer|header|page_number|unknown",
  "page": 1,
  "order": 12,
  "text": "...",
  "markdown": "...",
  "html": "<table>...</table>",
  "bbox": [0.1, 0.2, 0.8, 0.3],
  "headingPath": ["指南", "治疗", "一线治疗"],
  "assetPath": "assets/page-1-img-2.png",
  "parser": "mineru",
  "quality": "accepted|degraded|rejected",
  "issues": ["table_maybe_broken"],
  "metadata": {
    "ocrConfidence": "0.92",
    "tableCaption": "...",
    "imageCaption": "..."
  }
}
```

### 5.4 QualityReport

```json
{
  "docId": "ui-xxxx",
  "parser": "mineru",
  "status": "success|partial|failed",
  "qualityScore": 0.86,
  "summary": {
    "pageCount": 12,
    "blockCount": 240,
    "acceptedBlockCount": 198,
    "degradedBlockCount": 30,
    "rejectedBlockCount": 12,
    "tableCount": 8,
    "imageCount": 4,
    "ocrUsed": true
  },
  "issues": [
    {
      "stage": "parse",
      "severity": "warning",
      "code": "table_maybe_broken",
      "message": "第 4 页表格疑似断列",
      "page": 4,
      "blockId": "docId:block:000088"
    }
  ],
  "gate": {
    "indexable": true,
    "reason": "accepted_block_ratio_above_threshold"
  }
}
```

## 6. 质量门禁

### 6.1 Block 状态

| 状态 | 含义 | 是否进入检索索引 |
|---|---|---:|
| `accepted` | 内容清晰、结构可信、可作为知识 | 是 |
| `degraded` | 内容可读但有风险，如 OCR 低置信、页码缺失、表格不完整 | 默认否；可配置进入低权重索引 |
| `rejected` | 空块、乱码、重复页眉页脚、无法解释的残片 | 否 |

### 6.2 初始规则

第一版不追求复杂模型判断，使用确定性规则：

| 规则 | 命中后处理 |
|---|---|
| 文本为空或纯符号 | `rejected` |
| 乱码比例超过阈值 | `rejected` |
| 重复出现在多数页面的页眉页脚 | `rejected` 或 `degraded` |
| 页码块 | `rejected`，但保留到 artifact |
| 表格 HTML 无行列结构或列数异常 | `degraded` |
| OCR 置信度低于阈值 | `degraded` |
| 无页码但内容重要 | `degraded` |
| block 过短且不属于标题 | `degraded` |
| 图片无 caption 且无 OCR/VLM 描述 | `degraded` |

### 6.3 文档级门禁

文档级入库判断：

| 条件 | 处理 |
|---|---|
| `acceptedBlockCount = 0` | 文档解析失败，不进入索引 |
| `acceptedBlockRatio < 0.5` | 文档进入 `partial`，需人工复核 |
| `qualityScore < 0.6` | 默认不进入索引 |
| 扫描件未 OCR 成功 | 不进入索引 |
| parser 抛异常 | 记录失败，允许换 parser reparse |

阈值先放配置，后续由 golden set 调整。

## 7. 施工任务拆解

### Task 1: 建立竞品研究工作区

目标：把外部参考仓库拉到独立 research 目录，只读研究，不污染当前项目。

建议目录：

```text
temp/rag-research/
  WeKnora/
  ragflow/
  MinerU/
  docling/
  RAG-Anything/
  ragent/
  notes/
```

产出：

1. `temp/rag-research/notes/repo-map.md`
2. 每个仓库记录：解析模块路径、中间态结构、可迁移点、不能迁移点。

验收：

1. 每个仓库至少标出 3 个关键目录或文件。
2. 明确哪些代码可参考，哪些只是产品/理念参考。

### Task 2: 建立 PDF 样本集

目标：用真实 PDF 驱动解析器选型，而不是靠 README 判断。

样本目录：

```text
temp/rag-research/samples/
  clean-text-pdf/
  table-heavy-pdf/
  scanned-pdf/
  two-column-pdf/
  boss-provided-pdf/
```

样本要求：

1. 老板给的 PDF 至少 5 份。
2. 干净文本 PDF 至少 2 份。
3. 表格复杂 PDF 至少 2 份。
4. 扫描件或图片 PDF 至少 2 份。
5. 双栏或复杂版式 PDF 至少 1 份。

验收：

1. 每个样本有文件名、页数、类型、预期难点。
2. 样本清单写入 `temp/rag-research/notes/sample-manifest.md`。

### Task 3: 解析器横评

目标：对同一批 PDF 跑当前 PDFBox、MinerU、Docling，PaddleOCR-VL 作为可选路线记录。

对比维度：

| 维度 | 说明 |
|---|---|
| parse_success | 是否成功解析 |
| parsed_chars | 解析文本长度 |
| page_coverage | 页码覆盖情况 |
| heading_quality | 标题层级保留 |
| table_quality | 表格结构保留 |
| image_handling | 图片/OCR/图注处理 |
| formula_handling | 公式处理 |
| reading_order | 阅读顺序是否合理 |
| noise | 页眉页脚、目录、乱码污染 |
| speed | 解析耗时 |
| deployment_cost | 部署复杂度 |
| java_integration | Java 接入成本 |

产出：

```text
temp/rag-research/results/parser-benchmark.md
temp/rag-research/results/{sample}/{parser}/parsed.md
temp/rag-research/results/{sample}/{parser}/raw.json
temp/rag-research/results/{sample}/{parser}/quality-notes.md
```

验收：

1. 每个样本至少有 PDFBox 与一个外部解析器结果。
2. 每个 parser 有优缺点和适用场景。
3. 结论必须能回答：主解析器选谁，fallback 选谁，哪些场景必须 OCR。

### Task 4: 定义 ParsedArtifact 数据结构

目标：在不大改现有 `ParsedDocument` 的前提下，增加可落地的 artifact 模型。

建议新增 Java 类型：

```text
agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/spi/ParsedArtifact.java
agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/spi/DocumentBlock.java
agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/spi/QualityIssue.java
agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/spi/QualityReport.java
```

注意：是否实际新增文件由施工时确认，但概念边界必须按本节执行。

验收：

1. 能表达 `parsed.md`、blocks、assets、quality report。
2. 能兼容 PDFBox、MinerU、Docling 的输出。
3. 能向现有 `ParsedDocument` 降级转换。

### Task 5: 外部解析器适配层

目标：在 `ReaderRegistry` 思路基础上扩展 parser engine，不把 Python 工具硬塞进 Java Reader。

建议接口：

```text
ParserEngine
  name()
  supports(mimeType)
  parse(rawBytes, title, uri, processConfig) -> ParsedArtifact
```

第一版引擎：

1. `pdfbox`：现有 Java PDFBox，作为 baseline。
2. `mineru`：CLI 或 HTTP service 适配。
3. `docling`：CLI 或 HTTP service 适配。
4. `paddleocr_vl`：预留配置，不强制本阶段完成。

验收：

1. parser 可以按配置选择。
2. parser 失败时保留错误和状态。
3. 同一文档支持 reparse。
4. 外部解析器不可用时不会影响现有 PDFBox baseline。

### Task 6: 质量门禁实现

目标：把质量判断从口头规则变成可执行规则。

第一版规则：

1. 空块过滤。
2. 乱码比例检测。
3. 重复页眉页脚检测。
4. 页码块识别。
5. 表格异常检测。
6. OCR 低置信检测。
7. block 过短检测。
8. 文档级 accepted ratio 检测。

验收：

1. `quality.json` 能列出问题。
2. 每个 block 有 `accepted|degraded|rejected`。
3. rejected block 不进入索引。
4. degraded block 默认不进入索引，但配置可改。

### Task 7: 接入现有入库管线

目标：把质量门禁后的 clean markdown 接回现有 `IngestionPipeline`。

接入策略：

1. `ParsedArtifact` 生成 clean markdown。
2. clean markdown 转为现有 `ParsedDocument.content`。
3. block 级 metadata 合并到 chunk metadata。
4. `VectorRecord.metadata` 至少包含 `page`、`block_type`、`source_block_id`、`parser`、`quality`。

验收：

1. 现有 RAG retrieve 不被破坏。
2. 入库 chunk 可追溯到 block 和页码。
3. 低质量 block 不被 embedding。
4. BM25 tokens 不包含页眉页脚等 rejected 内容。

### Task 8: Debug Workbench 真实接口

目标：让前端能看到真实解析产物，不再依赖 mock fallback。

建议接口：

```text
GET  /api/rag-debug/documents/{docId}/parsed
GET  /api/rag-debug/documents/{docId}/blocks
GET  /api/rag-debug/documents/{docId}/quality
POST /api/rag-debug/documents/{docId}/reparse
POST /api/rag-debug/parser/benchmark
```

验收：

1. 选择文档后展示真实 `parsed.md`。
2. 展示 block 列表、页码、类型、质量状态。
3. 展示 `quality.json` 中的 issue。
4. 支持切换 parser 重新解析。
5. 前端能解释某个文档为什么不能入索引。

### Task 9: 阶段验收报告

目标：输出一份可给老板和团队看的阶段报告。

报告内容：

1. 样本集说明。
2. 各 parser 横评结果。
3. 当前选型：主 parser、fallback parser、OCR 路线。
4. 质量门禁命中统计。
5. 入库前后 chunk 对比。
6. 已知风险和下一阶段建议。

验收：

1. 报告能说明为什么选这个解析路线。
2. 报告能说明哪些垃圾被拦住。
3. 报告能说明哪些样本还不满足质量要求。

## 8. 里程碑

### Milestone A: 调研和样本横评

完成条件：

1. 六个重点仓库已 clone 或文档化。
2. PDF 样本集建立。
3. PDFBox、MinerU、Docling 至少两个 parser 对比完成。
4. 输出 parser-benchmark。

### Milestone B: 中间态和质量门禁

完成条件：

1. `ParsedArtifact`、`Block`、`QualityReport` 概念落地。
2. parser 输出统一转换到 artifact。
3. `quality.json` 可生成。
4. block 级 accepted/degraded/rejected 可见。

### Milestone C: 干净内容入库

完成条件：

1. 只用 accepted block 生成入库 Markdown。
2. 入库 chunk metadata 带页码、block 类型、source block。
3. rejected 内容不进入 embedding/BM25。
4. 现有 retrieve API 正常。

### Milestone D: 调试台可视化

完成条件：

1. Debug Workbench 展示真实 parsed、blocks、quality。
2. 支持 reparse。
3. 支持 parser 对比。
4. 支持解释某个文档为什么能或不能入索引。

## 9. 验收标准

### 9.1 功能验收

1. 上传 PDF 后能生成 `parsed.md`。
2. 上传 PDF 后能生成 block 列表。
3. 上传 PDF 后能生成 quality report。
4. 扫描件 PDF 无文本层时能明确失败或走 OCR 路线，不允许静默成功但内容为空。
5. 表格 PDF 能保留表格结构，至少以 Markdown table 或 HTML table 形式存在。
6. 页眉页脚重复内容默认不进入索引。
7. chunk metadata 能追溯到页码和 block。

### 9.2 质量验收

建议初始门槛：

| 指标 | 初始门槛 |
|---|---:|
| parse_success_rate | >= 90% |
| accepted_block_ratio | >= 70% |
| empty_indexed_chunk_count | 0 |
| rejected_block_indexed_count | 0 |
| page_metadata_coverage | >= 80% |
| table_preservation_sample_pass | >= 70% |
| parser_error_visible_rate | 100% |

这些门槛不是最终生产标准，只是地基阶段验收线。后续随样本集扩大再调整。

### 9.3 工程验收

1. `mvn -q -pl agentrt-rag test` 通过。
2. 影响 backend 时，相关 backend 测试通过。
3. 前端 TypeScript 检查通过。
4. 按项目 AGENTS 要求，改运行链路后必须重启 backend 并浏览器验证。
5. 不改 `chatmsg`。
6. 不破坏现有 `/api/knowledge/upload-file`、`/api/knowledge/retrieve-test`。

## 10. 风险和取舍

### 10.1 外部解析器部署复杂

MinerU、Docling、PaddleOCR-VL 都可能引入 Python、模型、Docker、GPU 或云 API。处理方式：

1. 保留 PDFBox baseline。
2. 外部 parser 通过 CLI/HTTP 隔离。
3. parser 不可用时返回明确状态。
4. 不把 Python 依赖混入 Java 主进程。

### 10.2 质量门禁误杀

规则过严会把有价值内容挡掉。处理方式：

1. 第一版只做低风险规则。
2. rejected/degraded 都保留到 artifact，允许人工查看。
3. 阈值配置化。
4. Debug Workbench 展示门禁原因。

### 10.3 中间态过度设计

如果一开始做完整文档对象模型，会拖慢施工。处理方式：

1. 内部先兼容 MinerU `content_list`。
2. `ParsedDocument.content` 仍是 Markdown。
3. block schema 保持最小字段。
4. 不做单元格级数据库建模。

### 10.4 解析质量和召回质量混淆

解析阶段不能保证最终回答正确。处理方式：

1. 本阶段只验收解析质量和入库前质量。
2. 召回、rerank、答案 groundedness 后续单独阶段验收。

## 11. 下一阶段预告

文档处理地基完成后，下一阶段再做：

1. block-aware chunk 和参数预览。
2. dense/BM25/hybrid/rerank 对比。
3. golden set 与 recall/MRR/noise 指标。
4. citation 和 evidence level。
5. 医疗版本冲突和 claim 级验证。
6. Agentic query rewrite、intent、MCP、memory。

下一阶段不能提前开始，除非本阶段至少完成 Milestone A、B、C。

## 12. 施工队执行口径

施工队不要理解成“加一个 PDF reader”。本阶段是建立文档处理地基：

1. 先研究和实测解析器。
2. 再定义中间态。
3. 再做质量门禁。
4. 最后接入现有入库。

每一步都必须有可视化产物和验收证据。没有 `parsed.md`、`blocks.jsonl`、`quality.json`、parser benchmark，就不能声称文档解析模块完成。

---

## QA Report

**质检时间：** 2026-07-06  
**质检结果：** 通过

### 覆盖检查

已覆盖用户要求：

1. 聚焦文档处理解析地基。
2. 明确先保证入库内容干净高质量。
3. 调研沉淀到阶段规划。
4. 给施工队可执行模块和验收标准。
5. 不按今天/明天拆，按阶段、模块、里程碑拆。

### 交付说明

本规划用于指导 RAG 文档处理地基阶段施工。执行前需按本文件建立研究目录、样本集和 parser benchmark，再进入代码实现。
