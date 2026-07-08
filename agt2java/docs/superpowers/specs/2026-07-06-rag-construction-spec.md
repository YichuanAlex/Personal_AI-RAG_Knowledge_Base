# RAG 文档处理地基 · 施工详案 v1

> 面向：施工队（AI/人类均适用）
> 前置：已读 `2026-07-06-rag-document-processing-foundation-plan.md`
> 关联：`temp/rag-research/` 下 6 个参考仓库均已 clone 并深读
> 日期：2026-07-06
> 
> **状态更新 (2026-07-06):** Task A（SPI 骨架）和 Task B（引擎实现）已全部完成。  
> 当前进行中：VisionCrossChecker 视觉交叉质检 + 管线 QA 验证。

---

## 0. 施工前确认

### 0.1 已有基线速览

```
agentrt-rag/
├── api/RagService.java          ← 对外门面，不动
├── spi/
│   ├── RagDocumentReader.java   ← Reader 接口：supportedMimeTypes() + read()
│   ├── ParsedDocument.java      ← record(title, content, metadata, sourceUri)
│   ├── Chunk.java               ← record(seq, content, tokenCount, metadata)
│   └── ...其他 SPI
├── ingest/
│   ├── IngestionPipeline.java   ← 主流程，谨慎改
│   ├── ReaderRegistry.java      ← MIME→Reader，注册式
│   ├── PdfDocumentReader.java   ← 当前 PDFBox Reader
│   ├── FixedSizeChunker.java    ← 当前切分器
│   └── ...
└── autoconfigure/
    └── RagAutoConfiguration.java ← Bean 注册顺序
```

### 0.2 关键约定

- Reader 失败返回 `null`，不抛异常
- 新数据类优先用 Java `record`
- 不改 `api/` 包（不动 RagService 签名）
- 不改 `chatmsg`
- 不改 `frontend/`
- 不动现有 PDFBox baseline

### 0.3 参考仓库速查

| 仓库 | 我们复用什么 |
|------|------------|
| **Docling** | `DoclingDocument` 数据模型 → 我们的 `ParsedArtifact`；`export_to_markdown/json` → 产物格式；`furniture` 页眉页脚分离 → QualityGate |
| **MinerU** | `_content_list_v2.json` 结构 → `blocks.jsonl`；`discarded_blocks` → QualityGate |
| **WeKnora** | `DocReader` 接口抽象 → `ParserEngine`；`EngineRegistry` 策略 → `ParserEngineRegistry`；`process_config` 覆盖 → IngestionContext |
| **RAGFlow** | 乱码检测 3 策略 → QualityGate 规则；`@@page##` 位置编码 → Block.provenance |
| **RAG-Anything** | `content_list` 标准格式；`insert_content_list()` 直接入库 API |
| **Ragent** | `sealed interface Block` → 我们的 Block；`BlockAwareChunkerDispatcher` → 未来 chunk；`IngestionContext` 状态包 |

---

## 1. 目标架构（施工后）

```
Upload File
  │
  ▼
ParserEngineRegistry
  ├── PdfBoxParserEngine    (baseline, 已有)
  ├── DoclingParserEngine   (CLI → Python)
  ├── MinerUParserEngine    (HTTP → FastAPI)
  └── PaddleOcrParserEngine (reserved)
  │
  ▼
ParsedArtifact
  ├── parsed.md
  ├── blocks.jsonl
  ├── content_list.json
  ├── quality.json
  └── assets/
  │
  ▼
QualityGate
  ├── accepted  blocks
  ├── degraded  blocks
  └── rejected  blocks
  │
  ▼
→ 现有 IngestionPipeline (chunk → embed → store)
```

---

## 2. 新增类清单（按创建顺序）

### Task 1: ParserEngine 抽象 + 注册表

**新建文件：**

#### 1.1 `agentrt-rag/src/main/java/.../spi/ParserEngine.java`

```java
package com.winning.ihs.agentrt.rag.spi;

import java.util.List;
import java.util.Map;

/**
 * 文档解析引擎 —— 一个引擎可处理多种 MIME，输出统一 ParsedArtifact。
 * 对应 WeKnora DocReader + Docling DocumentConverter 的合体抽象。
 */
public interface ParserEngine {

    /** 引擎标识，如 "pdfbox" / "docling" / "mineru" */
    String name();

    /** 引擎版本，如 "2.110.0" */
    String version();

    /** 支持的 MIME 类型列表 */
    List<String> supportedMimeTypes();

    /**
     * 解析文档原始字节 → 统一中间态产物。
     * 失败不要抛异常，通过 ParsedArtifact.status 反映。
     */
    ParsedArtifact parse(byte[] rawBytes, String fileName, String mimeType,
                         Map<String, Object> processConfig);
}
```

#### 1.2 `agentrt-rag/src/main/java/.../spi/ParserEngineRegistry.java`

直接复刻 `ReaderRegistry` 的模式（99% 一样），只是从 `RagDocumentReader` 换成 `ParserEngine`：

```java
public class ParserEngineRegistry {
    private final Map<String, ParserEngine> engineByName = new LinkedHashMap<>();
    private final Map<String, ParserEngine> engineByMime = new LinkedHashMap<>();
    private ParserEngine defaultEngine;

    public void register(ParserEngine engine) {
        engineByName.put(engine.name(), engine);
        for (String mime : engine.supportedMimeTypes()) {
            engineByMime.putIfAbsent(mime, engine);
        }
    }
    public ParserEngine resolveByName(String name) { ... }
    public ParserEngine resolveByMime(String mimeType) { ... }
    public Collection<ParserEngine> all() { ... }
}
```

#### 1.3 `agentrt-rag/src/main/java/.../spi/ParsedArtifact.java`

```java
package com.winning.ihs.agentrt.rag.spi;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 解析统一产物 —— 借鉴 DoclingDocument（树状） + RAG-Anything content_list（平铺）
 * + MinerU middle.json（全量留痕）。
 *
 * 注意：这个 record 替代不了现有的 ParsedDocument。ParsedDocument.content 仍是入库 Markdown，
 * ParsedArtifact 是对齐阶段新增的增强产物和调试产物。
 */
public record ParsedArtifact(
    String docId,           // 文档唯一标识
    String fileName,        // 原始文件名
    String mimeType,        // 原始 MIME
    String parserName,      // 使用的解析引擎名
    String parserVersion,   // 引擎版本
    String fileHash,        // sha256:...
    int pageCount,          // 总页数

    // ---- 产物路径（均为文件系统路径或 null） ----
    String parsedMarkdownPath,   // parsed.md
    String blocksPath,           // blocks.jsonl
    String contentListPath,      // content_list.json
    String qualityReportPath,    // quality.json
    String assetsDir,            // assets/ 目录
    String rawJsonPath,          // 解析器原始 JSON（全量留痕）

    // ---- 运行时数据（不入文件，直接存内存供后续阶段用） ----
    List<DocumentBlock> blocks,      // 结构化 block 列表
    QualityReport qualityReport,     // 质量报告

    // ---- 解析状态 ----
    ArtifactStatus status,       // SUCCESS / PARTIAL / FAILED
    String errorMessage,         // 失败原因（可选）
    Instant parsedAt             // 解析时间
) {
    public enum ArtifactStatus { SUCCESS, PARTIAL, FAILED }

    /** 向现有 ParsedDocument 降级转换，保持兼容 */
    public com.winning.ihs.agentrt.rag.spi.ParsedDocument toLegacyDocument() {
        return new com.winning.ihs.agentrt.rag.spi.ParsedDocument(
            fileName,
            blocks != null ? blocks.stream()
                .filter(b -> b.quality() == DocumentBlock.BlockQuality.ACCEPTED)
                .map(DocumentBlock::markdown)
                .collect(java.util.stream.Collectors.joining("\n\n"))
                : "",
            Map.of("parser", parserName, "pageCount", String.valueOf(pageCount)),
            "origin:" + fileName
        );
    }
}
```

#### 1.4 `agentrt-rag/src/main/java/.../spi/DocumentBlock.java`

```java
package com.winning.ihs.agentrt.rag.spi;

import java.util.List;
import java.util.Map;

/**
 * 文档结构块 —— 借鉴 Ragent sealed Block + Docling DocItemLabel + RAG-Anything content_list item。
 *
 * Ragent 用的是 sealed interface（HeadingBlock/ParagraphBlock/TableBlock/...），
 * 我们第一阶段不必搞 sealed hierarchy，用一个 record + type 字段足够，第二阶段再拆子类。
 */
public record DocumentBlock(
    String id,                  // docId:block:seq
    BlockType type,             // HEADING / TEXT / TABLE / IMAGE / EQUATION / CODE / LIST / HEADER / FOOTER / PAGE_NUMBER / UNKNOWN
    int pageNumber,             // 1-based
    int order,                  // 文档内阅读顺序
    String text,                // 纯文本
    String markdown,            // Markdown 表示（对表格就是 markdown table）
    String html,                // HTML 表示（对表格就是 <table>...</table>，对公式就是 MathML）
    double[] bbox,              // [x0, y0, x1, y1] 归一化坐标，可为 null
    List<String> headingPath,   // 标题路径 ["指南","治疗","一线治疗"]
    String assetPath,           // 关联图片路径，可为 null
    Map<String, String> metadata, // 扩展元数据
    BlockQuality quality        // ACCEPTED / DEGRADED / REJECTED
) {
    public enum BlockType {
        HEADING, TEXT, TABLE, IMAGE, EQUATION, CODE, LIST,
        HEADER, FOOTER, PAGE_NUMBER, UNKNOWN
    }

    public enum BlockQuality { ACCEPTED, DEGRADED, REJECTED }

    /** 解析产物中无 quality 的 block，默认 ACCEPTED */
    public DocumentBlock {
        if (quality == null) quality = BlockQuality.ACCEPTED;
    }
}
```

#### 1.5 `agentrt-rag/src/main/java/.../spi/QualityReport.java`

```java
package com.winning.ihs.agentrt.rag.spi;

import java.util.List;
import java.util.Map;

/**
 * 解析质量报告 —— 借鉴 MinerU discarded_blocks + RAGFlow 乱码检测 + Docling status。
 */
public record QualityReport(
    String docId,
    String parserName,
    String status,             // SUCCESS / PARTIAL / FAILED
    double qualityScore,       // 0.0 ~ 1.0

    QualitySummary summary,

    List<QualityIssue> issues,

    GateResult gate
) {
    public record QualitySummary(
        int pageCount,
        int blockCount,
        int acceptedBlockCount,
        int degradedBlockCount,
        int rejectedBlockCount,
        int tableCount,
        int imageCount,
        boolean ocrUsed
    ) {}

    public record QualityIssue(
        String stage,            // "parse" / "quality_gate"
        String severity,         // "error" / "warning" / "info"
        String code,             // 错误码: "empty_text" / "garbled" / "broken_table" / ...
        String message,          // 人类可读描述
        int page,                // 1-based
        String blockId           // 关联 block id
    ) {}

    public record GateResult(
        boolean indexable,       // 能否进入索引
        String reason            // "accepted_ratio_above_threshold" / "no_accepted_blocks" / ...
    ) {}
}
```

---

### Task 2: QualityGate 实现

**新建文件：**

#### 2.1 `agentrt-rag/src/main/java/.../spi/QualityGate.java`

```java
package com.winning.ihs.agentrt.rag.spi;

/**
 * 入库前质量门禁 —— 对 ParsedArtifact 中的所有 block 做规则判定，
 * 输出过滤后的 clean markdown 和带 quality 标记的 block 列表。
 *
 * 借鉴 RAGFlow 乱码检测 3 策略 + MinerU discarded_blocks 机制。
 */
public interface QualityGate {

    /**
     * 对解析产物做质量检查，修改 block.quality 字段为 ACCEPTED/DEGRADED/REJECTED。
     * 同时生成 QualityReport.gate。
     * 返回过滤后的 ParsedArtifact（block.quality 已标记）。
     */
    ParsedArtifact inspect(ParsedArtifact artifact);
}
```

#### 2.2 `agentrt-rag/src/main/java/.../ingest/DefaultQualityGate.java`

```java
/**
 * 第一版确定性规则（无 ML）：
 *
 * Block 级规则：
 *   1. 文本为空或纯符号 → REJECTED
 *   2. 乱码比例 > 阈值 → REJECTED （借鉴 RAGFlow _is_garbled_text）
 *   3. 页眉页脚重复 → REJECTED （type=HEADER/FOOTER 直接 REJECTED）
 *   4. 页码块 → REJECTED （type=PAGE_NUMBER 直接 REJECTED）
 *   5. 表格无行列结构 → DEGRADED
 *   6. block 过短且非标题 → DEGRADED
 *   7. OCR 置信度 < 阈值 → DEGRADED
 *
 * 文档级规则：
 *   1. acceptedBlockCount = 0 → indexable=false
 *   2. acceptedBlockRatio < 0.5 → PARTIAL, indexable=false
 *   3. qualityScore < 0.6 → indexable=false
 *
 * 全部阈值配置化 (RagProperties)。
 */
```

---

### Task 3: DoclingParserEngine 实现

**新建文件：**

#### 3.1 `agentrt-rag/src/main/java/.../ingest/DoclingParserEngine.java`

```java
/**
 * Docling 外部解析器，通过 ProcessBuilder 调用 Python CLI。
 *
 * 调用方式：
 *   python3 -c "
 *   from docling.document_converter import DocumentConverter
 *   c = DocumentConverter()
 *   r = c.convert('input.pdf')
 *   print(r.document.export_to_markdown())
 *   "
 *
 * 输入：rawBytes → 写入临时文件
 * 输出：解析 JSON → 映射到 ParsedArtifact
 *
 * DocItemLabel → BlockType 映射：
 *   text              → TEXT
 *   section_header    → HEADING
 *   table             → TABLE
 *   picture           → IMAGE
 *   code              → CODE
 *   formula           → EQUATION
 *   page_header       → HEADER
 *   page_footer       → FOOTER
 *   footnote          → TEXT (unnumbered)
 *   list_item         → LIST
 *
 * 关键优势：
 *   - furniture group 自动分离页眉页脚 → QualityGate 直接 REJECTED
 *   - 每个 item 有 page_no + bbox → citation 可定位
 *   - 表格自动 Markdown table 格式
 */
```

**核心实现要点**（不写完整代码，给施工队指示）：

1. `parse()` 方法：
   - 写 `rawBytes` 到临时文件 `/tmp/docling_xxx.pdf`
   - 执行 `ProcessBuilder` 调 Python venv
   - 解析 stdout 的 Markdown → `parsedMarkdownPath`
   - 解析 raw.json → 遍历 `body.children` → 映射为 `List<DocumentBlock>`
   - 将 `furniture.children` 中的 item 也加入 blocks 但 type 标记为 HEADER/FOOTER

2. Item → Block 映射逻辑（伪码）：
```
for item in doc.body.iterate_items():
    page = item.prov[0].page_no if item.prov else 1
    bbox = item.prov[0].bbox if item.prov else None

    switch item.label:
      "section_header" → Block(HEADING, text=item.text)
      "text"           → Block(TEXT, text=item.text)
      "table"          → Block(TABLE, markdown=toMarkdownTable(item.data.grid), html=toHtmlTable(item.data.grid))
      "picture"        → Block(IMAGE, assetPath=saveImage(item.image))
      "code"           → Block(CODE, text=item.code, markdown=f"```{item.language}\n{item.code}\n```")
      "formula"        → Block(EQUATION, text=item.formula)
      "page_header"    → Block(HEADER, text=item.text)
      "page_footer"    → Block(FOOTER, text=item.text)
```

3. 临时文件管理需 `@PreDestroy` 清理

4. Python venv 路径可配置（`RagProperties.docling.pythonPath`）

---

### Task 4: MinerUParserEngine 实现（预留）

**新建文件：**

#### 4.1 `agentrt-rag/src/main/java/.../ingest/MinerUParserEngine.java`

MinerU 推荐通过 HTTP 调用 FastAPI 服务，而非 CLI。

调用方式：
```
POST http://localhost:8000/tasks  (multipart file)
GET  http://localhost:8000/tasks/{taskId}
GET  http://localhost:8000/tasks/{taskId}/result
```

输出 `_content_list_v2.json` → 映射为 `List<DocumentBlock>`

MinerU 输出 type → BlockType 映射与 Docling 类似，但 table 输出是 HTML 而非 Markdown。

先写骨架类，不要求本阶段跑通。

---

### Task 5: RagAutoConfiguration 接入

**修改文件：**

#### 5.1 `agentrt-rag/src/main/java/.../autoconfigure/RagAutoConfiguration.java`

新增 Bean 定义：

```java
// 解析引擎注册表
@Bean
ParserEngineRegistry parserEngineRegistry(List<ParserEngine> engines) {
    ParserEngineRegistry registry = new ParserEngineRegistry();
    engines.forEach(registry::register);
    return registry;
}

// 已有 PDFBox → ParserEngine 适配
@Bean
ParserEngine pdfboxParserEngine(PdfDocumentReader pdfReader) {
    return new PdfBoxParserEngine(pdfReader); // 把现有 Reader 包装成 ParserEngine
}

// Docling 解析器（conditional: docling.enabled=true 且有 Python 路径）
@Bean
@ConditionalOnProperty("agentrt.rag.docling.python-path")
ParserEngine doclingParserEngine(RagProperties props) {
    return new DoclingParserEngine(props.getDocling());
}

// 质量门禁
@Bean
QualityGate qualityGate(RagProperties props) {
    return new DefaultQualityGate(props.getQuality());
}
```

#### 5.2 `agentrt-rag/src/main/java/.../config/RagProperties.java`

新增配置节：

```java
// Docling 配置
private Docling docling = new Docling();
public static class Docling {
    private String pythonPath = "";  // Python venv 路径
    private int timeoutSeconds = 300;
    private boolean enabled = false;
}

// MinerU 配置
private MinerU minerU = new MinerU();
public static class MinerU {
    private String apiUrl = "http://localhost:8000";
    private int timeoutSeconds = 600;
    private boolean enabled = false;
}

// 质量门禁配置
private Quality quality = new Quality();
public static class Quality {
    private double acceptedBlockRatioThreshold = 0.5;
    private double qualityScoreThreshold = 0.6;
    private double garbledRatioThreshold = 0.3;
}
```

---

### Task 6: IngestionPipeline 接入（最小改动）

**修改文件：**

#### 6.1 `agentrt-rag/src/main/java/.../ingest/IngestionPipeline.java`

在 `readDocument()` 方法中，**在**现有 ReaderRegistry.resolve 链路**之前**，加一段：

```java
// 优先走 ParserEngine 新通路（解析器在配置中启用时）
if (parserRegistry != null) {
    ParserEngine engine = parserRegistry.resolveByMime(mimeType);
    if (engine != null && isExternalParserEnabled(mimeType)) {
        ParsedArtifact artifact = engine.parse(rawBytes, title, uri, processConfig);
        if (artifact.status() == SUCCESS || artifact.status() == PARTIAL) {
            // 质量门禁
            artifact = qualityGate.inspect(artifact);
            if (artifact.qualityReport().gate().indexable()) {
                // 降级转 ParsedDocument，继续走现有 chunk→embed→store 链路
                return artifact.toLegacyDocument();
            }
        }
        // 失败回退到现有 Reader 链路
    }
}
// 现有链路（PDFBox etc）
// ... 不变 ...
```

改动范围：只加一个 if block，不影响原有代码路径。

---

## 3. 施工任务清单

### Task A: 数据模型落地 (30min)

| # | 动作 | 文件 |
|---|------|------|
| A1 | 新建 `ParserEngine.java` (interface) | `spi/ParserEngine.java` |
| A2 | 新建 `ParserEngineRegistry.java` (复刻 ReaderRegistry) | `spi/ParserEngineRegistry.java` |
| A3 | 新建 `ParsedArtifact.java` (record) | `spi/ParsedArtifact.java` |
| A4 | 新建 `DocumentBlock.java` (record) | `spi/DocumentBlock.java` |
| A5 | 新建 `QualityReport.java` (record) | `spi/QualityReport.java` |
| A6 | 新建 `QualityGate.java` (interface) | `spi/QualityGate.java` |

**验收**：`mvn -pl agentrt-rag compile` 通过（空接口 + record 编译无依赖）

### Task B: 解析引擎适配 (1h)

| # | 动作 | 文件 |
|---|------|------|
| B1 | 新建 `DefaultQualityGate.java` | `ingest/DefaultQualityGate.java` |
| B2 | 新建 `DoclingParserEngine.java` (骨架，先写死 JSON 解析) | `ingest/DoclingParserEngine.java` |
| B3 | 新建 `PdfBoxParserEngine.java` (包装现有 PdfDocumentReader) | `ingest/PdfBoxParserEngine.java` |
| B4 | 新建 `MinerUParserEngine.java` (骨架，预留) | `ingest/MinerUParserEngine.java` |
| B5 | 修改 `RagProperties.java` 加配置节 | `config/RagProperties.java` |
| B6 | 修改 `RagAutoConfiguration.java` 注册 Bean | `autoconfigure/RagAutoConfiguration.java` |

**验收**：`mvn -pl agentrt-rag compile` 通过；PdfBoxParserEngine 能拿到现有 Reader 的 Bean。

### Task C: Docling 跑通 (1h)

| # | 动作 |
|---|------|
| C1 | 复制 Docling venv 路径到 `application-local.yml` |
| C2 | 完善 `DoclingParserEngine` 的 Python 调用逻辑 |
| C3 | 完善 Docling JSON → List\<DocumentBlock\> 映射逻辑 |
| C4 | 准备 2 个测试 PDF（简单文本 + 表格）|
| C5 | 写单测验证 `parse()` 产出正确的 Block 列表 |
| C6 | 验证 `toLegacyDocument()` 降级转换内容正确 |

**验收**：单测通过；表格 PDF 输出至少 1 个 TABLE block；页眉页脚块被正确标记。

### Task D: IngestionPipeline 接入 (30min)

| # | 动作 |
|---|------|
| D1 | 修改 `IngestionPipeline.readDocument()` 加 ParserEngine 分支 |
| D2 | 确保 Docling 不可用时自动回退 PDFBox |
| D3 | 确保 QualityGate.rejected block 不进入 `toLegacyDocument()` |
| D4 | 验证 `mvn -pl agentrt-rag test` 全绿 |

### Task E: 调试前端适配 (30min)

| # | 动作 | 文件 |
|---|------|------|
| E1 | 更新 `ParsePanel.vue` 解析预览面板展示 | `temp/rag-debug-workbench/src/panels/ParsePanel.vue` |
| E2 | 更新 `PipelinePanel.vue` 管线状态展示生产数据 | `temp/rag-debug-workbench/src/panels/PipelinePanel.vue` |

---

## 4. 验收标准

### 4.1 功能验收

- [ ] 上传 PDF 后能选择解析器（PDFBox / Docling）
- [ ] Docling 解析产物的 `parsed.md` 内容正确（含表格）
- [ ] Block 列表包含正确的 type / page / quality
- [ ] QualityGate 标记了页眉页脚为 REJECTED
- [ ] Rejected block 不进入 ParsedDocument.content
- [ ] Docling 不可用时自动回退 PDFBox baseline
- [ ] 现有 `/api/knowledge/upload-file` 端点不受影响

### 4.2 工程验收

- [ ] `mvn -pl agentrt-rag test` 全绿
- [ ] 无新增编译警告
- [ ] 不改 `chatmsg`、不改 `frontend/`
- [ ] 不改 `api/RagService.java` 签名
- [ ] 不改 `api/ParsedDocument.java` 字段

---

## 5. 参考文件索引

### 外部仓库关键文件

| 文件 | 用途 |
|------|------|
| `temp/rag-research/docling/docling/document_converter.py` | Docling 主入口 DocumentConverter |
| `temp/rag-research/docling/docling/datamodel/document.py` | DoclingDocument 数据类 |
| `temp/rag-research/docling/docling/pipeline/standard_pdf_pipeline.py` | PDF Pipeline 全流程 |
| `temp/rag-research/docling/docling/models/stages/reading_order/` | Reading Order 算法 |
| `temp/rag-research/MinerU/mineru/cli/common.py:668` | MinerU do_parse 入口 |
| `temp/rag-research/MinerU/mineru/backend/pipeline/pipeline_middle_json_mkcontent.py:745` | content_list_v2 生成 |
| `temp/rag-research/WeKnora/internal/types/interfaces/document_parser.go` | DocReader 接口定义 |
| `temp/rag-research/WeKnora/internal/infrastructure/docparser/engine_registry.go` | 引擎注册表 |
| `temp/rag-research/WeKnora/internal/application/service/knowledge_process.go:3261` | resolveDocReader 分发逻辑 |
| `temp/rag-research/RAG Flow/deepdoc/parser/pdf_parser.py` | RAGFlow PDF 解析主文件 |
| `temp/rag-research/RAG-Anything/raganything/processor.py:2104` | insert_content_list API |
| `temp/rag-research/RAG-Anything/raganything/parser.py:1102` | 字段别名标准化 |
| `temp/rag-research/ragent/bootstrap/.../core/parser/model/Block.java` | Ragent sealed Block 接口 |
| `temp/rag-research/ragent/bootstrap/.../core/chunk/blockaware/BlockAwareChunkerDispatcher.java` | 分类型 Chunk 分发 |
| `temp/rag-research/ragent/bootstrap/.../ingestion/engine/IngestionEngine.java` | Pipeline 执行引擎 |
| `temp/rag-research/ragent/bootstrap/.../ingestion/domain/context/IngestionContext.java` | 管线上下文状态包 |

### 本仓库改文件

| 文件 | 改动类型 |
|------|---------|
| `agentrt-rag/src/main/java/.../spi/ParserEngine.java` | **新建** |
| `agentrt-rag/src/main/java/.../spi/ParserEngineRegistry.java` | **新建** |
| `agentrt-rag/src/main/java/.../spi/ParsedArtifact.java` | **新建** |
| `agentrt-rag/src/main/java/.../spi/DocumentBlock.java` | **新建** |
| `agentrt-rag/src/main/java/.../spi/QualityReport.java` | **新建** |
| `agentrt-rag/src/main/java/.../spi/QualityGate.java` | **新建** |
| `agentrt-rag/src/main/java/.../ingest/DefaultQualityGate.java` | **新建** |
| `agentrt-rag/src/main/java/.../ingest/DoclingParserEngine.java` | **新建** |
| `agentrt-rag/src/main/java/.../ingest/PdfBoxParserEngine.java` | **新建** |
| `agentrt-rag/src/main/java/.../ingest/MinerUParserEngine.java` | **新建** |
| `agentrt-rag/src/main/java/.../config/RagProperties.java` | **修改** |
| `agentrt-rag/src/main/java/.../autoconfigure/RagAutoConfiguration.java` | **修改** |
| `agentrt-rag/src/main/java/.../ingest/IngestionPipeline.java` | **修改** (加一段 if) |
| `temp/rag-debug-workbench/src/panels/ParsePanel.vue` | **修改** |
| `temp/rag-debug-workbench/src/panels/PipelinePanel.vue` | **修改** |

---

## 6. 施工顺序与依赖图

```
Task A (数据模型)
  │
  ├──▶ Task B (引擎适配)
  │      │
  │      ├──▶ Task C (Docling 跑通)
  │      │      │
  │      │      └──▶ Task D (Pipeline 接入)
  │      │             │
  │      │             └──▶ Task E (前端适配)
  │      │
  │      └──▶ (MinerU 后续阶段)
  │
  └──▶ (无其他依赖)
```

**建议**：一次性做完 Task A+B，然后 C+D+E 串联。总工时约 3h。

---

## 7. 安全阀

- 所有外部解析器用 `@ConditionalOnProperty` 控制开关
- Docling 超时 300s，MinerU 超时 600s
- 解析失败全部保留错误信息、写入日志、返回 `PARTIAL` 或 `FAILED` 状态
- PDFBox baseline 永远是 fallback，不可被 remove
- 新通路用独立配置 profile (`application-local.yml`) 激活，不影响生产环境

---

> 施工队执行前先读：`2026-07-06-rag-document-processing-foundation-plan.md`
> 有疑问先查本文件第 5 节的参考文件
> 每完成一个 Task 执行 `mvn -pl agentrt-rag compile` 确认编译
