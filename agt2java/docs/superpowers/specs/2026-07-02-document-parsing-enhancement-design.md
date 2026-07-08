# 文档处理增强 · 架构设计与开发计划

> 日期：2026-07-02  
> 状态：设计定稿，待施工  
> 面向：PM / 管理者 / 施工队 / 后端与前端联调  
> 关联：[RAG 真实全流程交付计划](./2026-07-01-rag-real-flow-delivery-plan.md) | [RAG 实施规格](../../../docinfos/设计方案/RAG实施规格.md)

---

## 0. 管理摘要

**问题**：当前文档解析仅支持 Markdown/纯文本/PDF 3 种格式，HTML 处理是正则暴力清洗（丢所有结构），与 Dify 支持的 20 种格式差距巨大。文档进不来 = RAG 引擎再强也验证不了。

**方案**：Apache Tika 作通用骨干（Java 原生，一行依赖，1000+ 格式），专项 Reader（JSoup/POI/PDFBox）补 Tika 弱项，PaddleOCR-VL 打扫描件硬骨头。

**效果**：Phase 1 完成后从 3 种格式 → 17 种格式；Phase 2 补结构保留（表格/标题/行列）；Phase 3 覆盖扫描件 PDF/图片。

---

## 1. 调研结论：为什么是 Apache Tika

| 对比维度 | Apache Tika | Docling (IBM) | Unstructured.io | PaddleOCR-VL |
|---|---:|---:|---:|---:|
| **语言** | Java 原生 | Python（跨进程） | Python（跨进程） | Python/云API |
| **格式覆盖** | 1000+ | ~6 | 64+ | 18（图片/扫描件优先） |
| **体积** | ~60MB | ~500MB（含模型） | ~2GB | ~1.2GB（本地） |
| **表格提取** | 弱 | 97.9% 准确 | 强 | 强（结构化Markdown） |
| **Maven 集成** | 一行依赖 | 需起 Python 服务 | 需起 Python 服务 | 云API或Docker |
| **生产验证** | 18 年（Apache 顶级） | 较新 | 较新 | 2026.6 最新 SOTA |
| **幻觉风险** | 零（文本提取） | 零 | 零 | ⚠️ 官方承认过度幻觉 |
| **适合场景** | 通用文档解析 | PDF 表格 | 复杂版面 | 扫描件/图片 |

**决策**：Tika 是骨干，专项 Reader 补弱项，OCR 打硬骨头。分层不是二选一，是各取所长。

---

## 2. Tika 弱点分析与补齐策略

| Tika 弱点 | 医疗场景影响 | 致命程度 | 补齐方案 |
|---:|---|:---:|---|
| PDF 表格提取弱 | 检验报告、病历表格全丢 | 🔴 | PDFBox 专项（P2）+ PaddleOCR（P3） |
| HTML 结构扁平 | 电子病历富文本结构丢失 | 🔴 | JSoup 保留标题/表格/列表层级（P1） |
| XLSX 行列丢失 | 检验数据表格变一坨 | 🔴 | Apache POI 专项行列解析（P2） |
| PPTX 结构丢失 | MDT 讨论 PPT 乱序 | 🟡 | Apache POI 按 Slide 顺序（P2） |
| DOCX 无标题标记 | Word 病历层级丢失 | 🟡 | Apache POI 保留标题/表格标记（P2） |
| 扫描件无文本层 | 历史病历扫描件全灭 | 🔴 | PaddleOCR-VL（P3） |
| VTT 字幕有限 | 远程会诊记录 | 🟡 | 后续专项 Reader（P4） |

---

## 3. 整体架构

```text
                    用户上传文件 (任意格式, byte[])
                            │
                            ▼
              ┌─────────────────────────┐
              │   FormatDetector         │
              │   Tika.detect(byte[])    │  ← 魔数自动检测 MIME
              │   → MIME type            │
              │   → 是否有文本层?         │
              └────────────┬────────────┘
                           │
              ┌────────────▼────────────┐
              │   ReaderRegistry         │  ← Map<MIME, RagDocumentReader>
              │   可注册 / 可覆盖 / 有优先级 │
              └────────────┬────────────┘
                           │
         ┌─────────────────┼─────────────────────┐
         ▼                 ▼                     ▼
   有文本层文档          有结构文档             扫描件/纯图片
         │                 │                     │
   ┌─────┴──────┐   ┌─────┴──────────┐   ┌──────┴──────────┐
   │TikaReader  │   │专项 Reader      │   │PaddleOcrReader  │
   │(默认兜底)  │   │                │   │(Phase 3)        │
   │            │   │JSoup (HTML)    │   │                 │
   │1000+ 格式  │   │POI (DOCX/XLSX/ │   │扫描件PDF/图片   │
   │零幻觉      │   │     PPTX)      │   │手写体/印章      │
   │            │   │PDFBox (PDF)    │   │                 │
   └─────┬──────┘   └─────┬──────────┘   └──────┬──────────┘
         │                 │                     │
         └─────────────────┼─────────────────────┘
                           │
                           ▼
              ┌─────────────────────────┐
              │   ParsedDocument        │
              │   (统一输出)             │
              │   content + metadata    │
              │   + sourceFormat        │
              │   + extractionMethod    │  ← "native" / "ocr"
              └────────────┬────────────┘
                           │
                           ▼
              ┌─────────────────────────┐
              │   IngestionPipeline      │  ← 现有流水线，不改逻辑
              │   Chunker → Embedder →  │
              │   VectorStore            │
              └─────────────────────────┘
```

**关键设计决策**：

1. **Tika 是默认兜底** —— 任何未注册专项 Reader 的 MIME 类型走 Tika
2. **专项 Reader 覆盖 Tika 弱项** —— HTML/PDF/DOCX/XLSX/PPTX 每个弱项有对应专项 Reader
3. **`extractionMethod` 元数据标记** —— "native"（文本提取）vs "ocr"（OCR 识别），检索时提示 LLM 注意 OCR 可能有幻觉
4. **ReaderRegistry 可插拔** —— 后续新增格式不需要改 IngestionPipeline，注册即可
5. **格式自动检测** —— 用户拖文件不选格式，Tika 读魔数自动识别

---

## 4. 新增 SPI 接口

```java
// agentrt-rag/spi/RagDocumentReader.java
public interface RagDocumentReader {
    /** 支持的 MIME 类型列表，如 ["text/html", "application/pdf"] */
    List<String> supportedMimeTypes();

    /** 从字节数组解析文档，失败返回 null（不抛异常） */
    ParsedDocument read(byte[] rawBytes, String title, String uri);
}
```

设计原则：
- 与 RagEmbedder / RagChunker 同层 SPI，可插拔
- 失败不抛异常，返回 null 让调用方降级
- 支持多个 Reader 注册同一 MIME（Registry 按优先级选第一个成功的）

---

## 5. Phase 划分

### Phase 1：Tika 骨干 + ReaderRegistry 架构 【今天】

**目标**：一行依赖，3 种格式 → 17 种格式，架构可插拔。

| # | 任务 | 文件 | 说明 |
|---:|---|------|---|
| P1-0 | 加依赖 | `agentrt-rag/pom.xml` | `tika-parsers-standard-package:3.1.0` + `jsoup:1.18.1` |
| P1-1 | SPI 接口 | `spi/RagDocumentReader.java` | 新增接口，supportedMimeTypes() + read() |
| P1-2 | Tika 默认 Reader | `ingest/TikaDocumentReader.java` | 1000+ 格式兜底，AutoDetectParser，大文件保护 |
| P1-3 | Reader 注册中心 | `ingest/ReaderRegistry.java` | MIME→Reader 映射，通配符 fallback，可注册/覆盖 |
| P1-4 | HTML 专项 Reader | `ingest/JsoupHtmlReader.java` | 替代正则暴力清洗，保留标题/表格/列表/链接文本，XSS 防护 |
| P1-5 | PDF Reader 改造 | `ingest/PdfDocumentReader.java` | 实现 RagDocumentReader，保留现有 byte[]→PDFBox→纯文本逻辑 |
| P1-6 | 管线重构 | `ingest/IngestionPipeline.java` | 走 ReaderRegistry 分发，删除内联 readHtml() 正则方法 |
| P1-7 | 自动装配 | `autoconfigure/RagAutoConfiguration.java` | 注入所有 Reader Bean → ReaderRegistry |
| P1-8 | 单测 + fixture | `src/test/` | 真实 DOCX/XLSX/HTML/PDF/CSV 文件解析测试 |

**依赖变更**：
```xml
<!-- agentrt-rag/pom.xml -->
<dependency>
  <groupId>org.apache.tika</groupId>
  <artifactId>tika-parsers-standard-package</artifactId>
  <version>3.1.0</version>
</dependency>
<dependency>
  <groupId>org.jsoup</groupId>
  <artifactId>jsoup</artifactId>
  <version>1.18.1</version>
</dependency>
```

**验收标准**：
- DOCX/XLSX/PPTX/EPUB/CSV/EML/HTML/PDF 上传后成功解析
- Tika 作默认兜底，JSoup 处理 HTML，PDFBox 处理 PDF
- ReaderRegistry 日志输出分发路径
- 所有单测绿，mvn test 通过
- IngestionPipeline 不再包含正则 HTML 清洗代码

---

### Phase 2：POI 专项 + 表格增强 【本周】

**目标**：Tika 弱项专项补强，医疗表格数据完整保留。

| # | 任务 | 文件 | 说明 |
|---:|---|------|---|
| P2-1 | POI DOCX Reader | `ingest/PoiDocxReader.java` | 保留标题层级（Heading1-6→#）、表格结构（→markdown table）、段落 |
| P2-2 | POI XLSX Reader | `ingest/PoiXlsxReader.java` | 逐个 Sheet 解析，Sheet 名作二级标题，每行→markdown table row |
| P2-3 | POI PPTX Reader | `ingest/PoiPptxReader.java` | 按 Slide 顺序提取，Slide 标题→### 标题，内容→段落 |
| P2-4 | PDF 表格增强 | `ingest/PdfDocumentReader.java` | PDFBox 表格检测→Markdown table，失败退化纯文本 |
| P2-5 | 分块预览端点 | backend + frontend | `POST /api/knowledge/preview-chunks`，前端「预览分块」按钮 |
| P2-6 | POI 单测 | `src/test/` | 医疗 DOCX/检验 XLSX/MDT 讨论 PPTX 解析测试 |

**验收标准**：
- 医疗 DOCX 病历标题/表格结构完整保留
- XLSX 检验数据每一行正确，Sheet 名不丢失
- PPTX MDT 讨论各 Slide 文本顺序正确
- PDF 检验报告表格→Markdown table
- 前端可预览分块效果，调整 chunk size 后预览变化

---

### Phase 3：PaddleOCR-VL 扫描件 【下周】

**目标**：历史病历扫描件/图片类文档可解析。

| # | 任务 | 文件 | 说明 |
|---:|---|------|---|
| P3-1 | OCR Reader | `ingest/PaddleOcrReader.java` | 百度智能云 SDK，异步提交+轮询，输出结构化 Markdown |
| P3-2 | 无文本层检测 | `ingest/IngestionPipeline.java` | Tika 检测无文本层 → 自动触发 OCR |
| P3-3 | 配置开关 | `RagProperties.java` | `agentrt.rag.ocr.provider=baidu|local|disabled` |
| P3-4 | OCR 幻觉标记 | 全链路 | extractionMethod="ocr" → 检索 prompt 提醒 LLM 审慎对待 |
| P3-5 | 本地部署方案 | docker-compose | PaddleOCR-VL Docker 自托管（数据不出域，后续启用） |

**验收标准**：
- 扫描件 PDF/纯图片上传后成功 OCR 为结构化 Markdown
- OCR 结果标记 extractionMethod="ocr"，检索时 LLM 知晓
- 有文本层 PDF 仍走 PDFBox，不浪费 OCR 额度
- 云 API 新用户 200 页免费额度可用

---

### Phase 4：医疗专项增强 【远期】

| 任务 | 说明 |
|---|---|
| VTT 字幕 Reader | 远程会诊记录字幕解析 |
| 医疗表格 NER | 检验指标/参考值/异常标记识别 |
| 敏感信息脱敏 | 患者姓名/身份证/电话号码自动脱敏 |
| 医学 Ontology 映射 | MedicalEntityTagger 升级 LLM-based NER |

---

## 6. 覆盖矩阵

| 格式 | Dify | Phase 1 (Tika) | Phase 2 (POI增强) | Phase 3 (OCR) |
|---|:---:|:---:|:---:|:---:|
| MD / MARKDOWN / MDX | ✅ | ✅ | — | — |
| TXT | ✅ | ✅ | — | — |
| HTML / HTM | ✅ | ✅ (JSoup 结构) | — | — |
| PDF | ✅ | ✅ (PDFBox) | ✅ 表格 | ✅ 扫描件 |
| DOCX | ✅ | ✅ (Tika) | ✅ 标题+表格 | — |
| DOC | ✅ | ✅ (Tika) | — | — |
| XLSX | ✅ | ✅ (Tika) | ✅ 行列 | — |
| XLS | ✅ | ✅ (Tika) | — | — |
| PPTX | ✅ | ✅ (Tika) | ✅ Slide顺序 | — |
| PPT | ✅ | ✅ (Tika) | — | — |
| CSV | ✅ | ✅ (Tika) | — | — |
| EPUB | ✅ | ✅ (Tika) | — | — |
| EML | ✅ | ✅ (Tika) | — | — |
| MSG | ✅ | ✅ (Tika) | — | — |
| XML | ✅ | ✅ (Tika) | — | — |
| PROPERTIES | ✅ | ✅ (Tika) | — | — |
| VTT | ✅ | ⚠️ (Tika 有限) | — | — |
| 图片/扫描件 | ❌ | ❌ | — | ✅ OCR |
| **覆盖比** | **20/20** | **17/20** | **质的提升** | **+扫描件** |

---

## 7. 医疗场景特别设计

| 风险 | 措施 | 所属 Phase |
|---|---|---|
| **OCR 幻觉** | extractionMethod 标记 "native"/"ocr"，检索 metadata 标注，LLM prompt 提醒审慎对待 OCR 结果 | P3 |
| **表格截断** | POI 专项保留行列，PDF 表格增强，FixedSizeChunker 有标题边界保护不改 | P1+P2 |
| **敏感信息泄漏** | Reader 只提取文本，不提取图片/嵌入对象；云 OCR 配置加密传输 | P1+P3 |
| **大文件 DOS** | TikaReader 拒绝 >50MB 文件，>1M chars 截断 WARN；OCR 限额单页 ≤20MB | P1 |
| **中文医疗术语** | MedicalEntityTagger 已有 150+ 实体字典，解析后自动标注疾病/药物/科室 | 已实现 |
| **HTML XSS 注入** | JSoup.clean() 白名单模式，script/style/onerror 不入库 | P1 |
| **PDF 加密文档** | PDFBox 检测加密 → 返回 null + WARN「文档已加密无法解析」 | P1 |

---

## 8. 开发 TODO 清单

### Phase 1 完整 TODO

| # | TODO-ID | 内容 |
|---:|---|---|
| P1-0 | `TODO-e8fdae62` | agentrt-rag/pom.xml 加 Tika 3.1.0 + JSoup 1.18.1 |
| P1-1 | `TODO-a08b68e2` | 新增 RagDocumentReader SPI 接口 |
| P1-2 | `TODO-32bfe018` | TikaDocumentReader（默认兜底，1000+格式） |
| P1-3 | `TODO-d55ee476` | ReaderRegistry（MIME 分发 + 优先级 + 可覆盖） |
| P1-4 | `TODO-376b346d` | JsoupHtmlReader（替代正则暴力清洗，保留标题/表格/列表） |
| P1-5 | `TODO-2be60cc8` | PdfDocumentReader 改实现 RagDocumentReader SPI |
| P1-6 | `TODO-5ba6b737` | IngestionPipeline 重构走 ReaderRegistry |
| P1-7 | `TODO-4cd4429c` | RagAutoConfiguration 装配 Reader 链 |
| P1-8 | `TODO-874073fe` | 单测 + 真实 fixture 文件 |

### Phase 2 完整 TODO

| # | TODO-ID | 内容 |
|---:|---|---|
| P2-1 | `TODO-9870a42e` | PoiDocxReader + PoiXlsxReader + PoiPptxReader |
| P2-2 | `TODO-40fda37f` | PDF 表格提取增强 |
| P2-3 | `TODO-8e0add37` | 分块预览端点 + 前端组件 |

### Phase 3 完整 TODO

| # | TODO-ID | 内容 |
|---:|---|---|
| P3-1 | `TODO-a211584a` | PaddleOcrReader — 云 API 先行，本地部署后续 |

---

## 9. 实施顺序

```text
今天 ──→ Phase 1（Tika 骨干）
           Phase 1 完成 = 格式覆盖从 3→17，立即可交付上线

明天 ──→ Phase 2（POI 专项 + 表格增强）
           Phase 2 完成 = 医疗表格/标题/行列结构完整保留

下周 ──→ Phase 3（PaddleOCR-VL 扫描件）
           Phase 3 完成 = 历史病历扫描件可解析
```

**每个 Phase 独立可交付，互不阻塞。** Phase 1 完成就能宣称支持 17 种格式，Phase 2 提升质量，Phase 3 覆盖扫描件。

---

## 10. 与已有文档的关系

| 已有文档 | 关系 |
|---|---|
| `docinfos/设计方案/RAG实施规格.md` | 架构边界、模块约束、长期分期依据——本文在其基础上细化"文档解析"子域 |
| `2026-07-01-rag-real-flow-delivery-plan.md` | 本文是其 Phase 1（文档处理真实化）的深度细化版，原 Phase 1 的 PDF/HTML Reader 方案已被 Tika+Registry 架构覆盖 |
| `2026-06-30-knowledge-management-ui-design.md` | UI 布局参考——文件上传/预览分块/状态回传的前端组件在此 spec 基础上新增 |
| `docinfos/reprot_ppt/RAG模块-交付报告-v1.0.html` | 历史交付基线——本文是对文档解析维度的增强 |
| `docinfos/reprot_ppt/RAG模块-代码评审报告-v1.0.html` | 代码质量参考——问题清单中的 PDF 协议错误、HTML 正则清洗在本方案中一并修复 |

---

## 11. 施工队开工复述要求

动代码前必须确认：

1. **本文是文档处理增强的 SSOT**，P1 优先于旧交付计划中的 PDF/HTML 临时方案
2. **先加依赖，再写 SPI，再写 Reader，再改 Pipeline** —— 顺序不能乱
3. **Tika 是默认兜底，专项 Reader 只覆盖 Tika 弱项** —— 不要重复造轮子
4. **单测必须覆盖真实文件** —— test/resources/fixtures/ 放真实小文件
5. **验收必须浏览器端到端** —— 上传真实 DOCX/PDF/HTML，检索可命中
6. **不改 IngestionPipeline 的 Chunker→Embedder→VectorStore 逻辑** —— 只改 Reader 分发层
