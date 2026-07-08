# RAG / Knowledge 模块实施规格（交付 DeepSeek 执行）

> 版本：v0.2 · 日期：2026-07-06 · 状态：**Phase 1/2 已完成，Phase 3 进行中**
> 角色分工：**规划与文档**由架构方（本文作者）负责；**编码执行**由 DeepSeek 按本文落地。
> 定调结论：**对齐 [`记忆设计.md`](./记忆设计.md) v2.0 的 Knowledge/RAG 定位**；[`RAG设计.md`](./RAG设计.md) 的本体驱动 RAG / GraphRAG 列为**远期 Phase、评估数据驱动按需启用**，本期不实现。
> 关联：[`记忆设计.md`](./记忆设计.md)（Memory≠Knowledge 分层、knowledge_search、embedding 配置）· [`嵌入集成.md`](./嵌入集成.md)（S1/S3 可插拔交付形态）· [`对接标准.md`](./对接标准.md)（Bundle 资源包）
> 
> **当前代码实现见 [`agentrt-rag/`](../../agentrt-rag/) 模块：**
> - ParserEngine SPI + PdfBoxParserEngine / DoclingParserEngine / MinerUParserEngine
> - VisionCrossChecker 视觉交叉质检（豆包/Qwen-VL）
> - QualityGate 质量门禁（乱码检测 + block 级规则）
> - BGE-M3 Embedding + RRF Hybrid Retrieval + BGE-Reranker

---

## 0. 给 DeepSeek 的执行总则（先读这条，违反即返工）

1. **只动 RAG 模块自己的代码**。这是协作项目，除"§9 接缝点"明确列出的极少数主系统改动外，**禁止改动 `core/memory`、`chat`、`sess`、`tools` 下的既有逻辑**。接缝改动必须是"新增调用"而非"改写现有行为"。
2. **主系统只能依赖一个接口 `RagService`**。底层 embedding / 向量库 / 切分 / 重排全部可替换，主系统零感知。任何让主系统直接 import 向量库类型、embedding 实现类的写法，一律不通过。
3. **沿用项目既有范式，不要自创风格**：
   - 可切换实现 = `@AutoConfiguration` + `@Conditional`/`@ConditionalOnProperty` + `@ConditionalOnMissingBean`（参照 `auto/configure/MemoryServiceAutoConfiguration.java`）。
   - 工具 = 继承 `AbstractAgentTool`，`@Tool` 注解 + `ToolInfo` 双语 prompt（参照 `tools/mem/MemorySearchTool.java`）。
   - 配置 = `@ConfigurationProperties`，挂在 `AgentRTProp` 下（参照 `core/config/MemoryConfig.java`）。
4. **Spring AI 1.1.7 已在 classpath**（`spring-ai-bom 1.1.7`）。底层抽象**直接用 Spring AI 的 `EmbeddingModel`/`VectorStore`/`Document`**，不自造抽象层。**注意**：本文给出的 Spring AI 类名/方法签名以公开 API 为准，DeepSeek 落地前**必须对照本机 classpath 里 1.1.7 的实际签名核对**，以实际为准。
5. **每个阶段产出都要能编译 + 带测试**。摄入和检索分别要有单测；检索要有一个可跑的评估用例集（§10）。不许"写完不验证"。
6. **不实现的清单（§11）里的东西一律不碰**，除非本文档后续版本明确解禁。看到 `RAG设计.md` 里的 OWL/SWRL/Neo4j/GraphRAG，**不要照着写**。

---

## 1. 范围与定调

### 1.1 这个模块是什么 / 不是什么

| | 说明 |
|---|---|
| **是** | 文档知识库的 RAG：把文档摄入（切分→embedding→入向量库），对外提供 hybrid 检索（向量 + BM25 + RRF 融合 + 可选重排），通过 `knowledge_search` 工具与上下文注入接入 Agent。 |
| **不是** | 不是 Agent 记忆系统（`core/memory` 那套对话驱动的短原子）。二者**并存、分离、互不改写**。 |
| **本期不做** | 本体（OWL/SWRL）驱动检索、GraphRAG、知识图谱多跳、社区摘要——见 `RAG设计.md`，列为远期。 |

### 1.2 定调依据（直接引自 `记忆设计.md` v2.0）

本模块的定位**不是我们新发明的**，而是 `记忆设计.md` 已经写死的：

- **§1.2**「Memory ≠ Knowledge：发生过什么 → Memory；**稳定可引用知识 → Knowledge/RAG**」
- **§2.2**「原 REFERENCE → **不写 Memory，走 Knowledge / RAG**」
- **§7.1**「**Knowledge（.agent / RAG）不在 Memory 表**；在 system 构建阶段单独载入，**优先级高于 Memory**」
- **§7.8** 工具面：`knowledge_search` → 域 Knowledge → **「包装 RAG」**
- **§10** Embedding 基础设施：`bge-m3` / `dimensions: 1024` / **多 provider 列表** / `fallbackMode: bm25_only` / `vectorWeight: 0.7` / `bm25Weight: 0.3` / `mergeMode: union`
- **§11** 优先级链：`Knowledge（.agent/RAG） > user core_slot > workspace Atom > Episodic 原文`
- **§12** 配置：`knowledge: ragEnabled: true`

> **一句话**：记忆设计文档要求"有一个独立的 Knowledge/RAG 层、用 knowledge_search 包装、用 bge-m3 + 0.7/0.3 hybrid + bm25 兜底、provider 可切换、优先级高于记忆"。本模块就是把这段需求落地。

### 1.3 与 `RAG设计.md` 的关系（必须向团队说明白）

`RAG设计.md` 描述本体驱动 RAG + GraphRAG，是**远期愿景**，与 `记忆设计.md` 的务实 Knowledge/RAG 方向**不一致**。本期实施**以 `记忆设计.md` 为准**。`RAG设计.md` 的能力映射到本模块的演进路线：

| RAG设计.md 的能力 | 本模块归属 |
|---|---|
| 向量检索 + 元数据过滤 | ✅ Phase 1（本期） |
| hybrid + rerank | ✅ Phase 1（本期，记忆设计 §10 已要求 hybrid） |
| 按本体类切分、本体标注元数据 | ⏸ Phase 3：先用结构化 metadata（疾病/科室/阶段标签），不上 OWL |
| GraphRAG 多跳、社区摘要 | ⏸ Phase 4：仅当评估暴露"跨文档多跳失败"才启用，且优先轻量属性图 |
| OWL/SWRL 规则推理 | ❌ 暂不规划，除非业务明确需要可形式化的临床决策规则 |

---

## 2. 模块边界与工程结构

### 2.1 物理边界：独立 Maven 子模块

新建子模块 `agentrt-rag`，主运行时 `agentrt` 依赖它。这样别的系统也能单独 Maven 依赖复用（呼应 `嵌入集成.md` 的可插拔交付理念）。

```
ihs_agtjava/
├── pom.xml                      # 【改】聚合 pom：<packaging>pom</packaging> + <modules>
├── agt2java/                    # 主运行时（artifactId: agentrt）
│   └── pom.xml                  # 【改】新增 <dependency> agentrt-rag
└── agentrt-rag/                 # 【新】RAG 子模块（本模块全部代码）
    ├── pom.xml                  # 依赖 spring-ai 抽象 + pgvector 实现 + 主模块的 tools/base 契约
    └── src/main/java/com/winning/ihs/agentrt/rag/
        ├── api/                 # 对外：RagService 门面 + DTO（主系统唯一依赖面）
        ├── spi/                 # 可替换 Provider 接口（embedding/store/chunker/reranker）
        ├── ingest/              # 摄入管线
        ├── retrieve/            # 检索管线
        ├── store/               # VectorStore 实现（pgvector 起步）
        ├── tool/                # knowledge_search 等 AgentTool
        ├── config/              # @ConfigurationProperties: RagProperties
        └── autoconfigure/       # @AutoConfiguration + @Conditional 装配
```

> **现状确认**：`ihs_agtjava/pom.xml` 当前**已存在**（聚合层），`agt2java/pom.xml` 的 parent 是 `spring-boot-starter-parent 3.4.5`，`spring-ai.version=1.1.7`。DeepSeek 落地第一步先确认聚合 pom 的 `<modules>` 写法，把 `agentrt-rag` 挂进去。

### 2.2 依赖方向（铁律）

```
agentrt（主运行时）
   │ 依赖
   ▼
agentrt-rag.api  ◀── 主系统只 import 这个包
   │
   ├─ spi（接口）◀── autoconfigure 按配置绑定实现
   └─ 内部 ingest/retrieve/store/tool（主系统看不到）
```

- `agentrt-rag` **可以**依赖主模块的 `tools/base`（`AgentTool`/`AbstractAgentTool`/`ToolInfo` 契约）和 Spring AI。
- `agentrt-rag` **禁止**依赖主模块的 `core/memory`、`chat`、`sess` 业务类（否则又耦合死）。需要的公共类型（如 `workspaceScope` 解析）通过参数传入，不直接 import。

---

## 3. 核心接口定义（SPI）

> 以下为**目标接口**。Spring AI 类型签名以 classpath 1.1.7 实际为准。

### 3.1 对外门面：`RagService`（主系统唯一依赖）

```java
package com.winning.ihs.agentrt.rag.api;

public interface RagService {

    /** 检索：返回排序后的知识片段。主系统只调这一个。 */
    List<KnowledgePassage> retrieve(RagQuery query);

    /** 摄入：把一个文档源切分、embedding、入库。供管理端/批处理调用。 */
    IngestResult ingest(IngestRequest request);

    /** 删除某知识范围（按 docId / collection / workspaceScope）。 */
    int delete(DeleteRequest request);

    /** 能力探针：embedding/向量库是否就绪（用于降级决策）。 */
    RagHealth health();
}
```

DTO（全部放 `api` 包，主系统可见；字段最小化）：

```java
record RagQuery(
    String query,
    String workspaceScope,   // 复用记忆系统的隔离维度，见 §9.4
    String collection,       // 知识集合/库名，可空=默认
    Map<String,String> filters, // 结构化过滤：疾病/科室/阶段等（Phase 3 用本体标签）
    int topK,
    double minScore,         // 相关度阈值，低于此不返回（修正现有 memory 检索 minScore 失效问题）
    RetrieveMode mode        // VECTOR_ONLY | HYBRID | HYBRID_RERANK
) {}

record KnowledgePassage(
    String id, String docId, String content,
    double score, Map<String,String> metadata,
    String sourceUri         // 溯源：原始文档定位
) {}

record IngestRequest(String collection, String workspaceScope,
    DocumentSource source, IngestOptions options) {}

record IngestResult(int docs, int chunks, int embedded, List<String> failures) {}
```

### 3.2 可替换 Provider 接口（spi 包）

每个都对应一种"可换的零件"，用 `@ConditionalOnProperty` 选实现：

```java
package com.winning.ihs.agentrt.rag.spi;

/** 向量化：默认实现包装 Spring AI EmbeddingModel；可换 OpenAI/Ollama/本地 bge */
interface RagEmbedder {
    float[] embed(String text);
    List<float[]> embedBatch(List<String> texts);   // 必须真批量，见 §0/§5
    int dimension();
    String modelId();
}

/** 向量存储：默认 pgvector；抽象等价 Spring AI VectorStore，规模到了换 Qdrant */
interface RagVectorStore {
    void upsert(List<VectorRecord> records);
    List<ScoredRecord> search(float[] queryVector, int topK, Map<String,String> filters, String scope);
    int deleteByDoc(String docId, String scope);
    void ensureSchema(int dimension);   // 建表 + HNSW 索引
}

/** 文档切分：默认固定大小+overlap；Phase 1 加 contextual 前缀 */
interface RagChunker {
    List<Chunk> chunk(ParsedDocument doc, ChunkOptions options);
}

/** 关键词召回：默认 PG 全文/trigram + jieba；与向量路并列 */
interface RagLexicalRetriever {
    List<ScoredRecord> search(String query, List<String> tokens, int topK, Map<String,String> filters, String scope);
}

/** 重排：默认 no-op；可挂 bge-reranker cross-encoder（HTTP）。注意：这是务实增强，两份设计文档未写，属本规格新增项 */
interface RagReranker {
    List<ScoredRecord> rerank(String query, List<ScoredRecord> candidates, int topN);
}
```

> **设计意图**：`RagEmbedder`/`RagVectorStore` 内部用 Spring AI 的 `EmbeddingModel`/`VectorStore`，但**对外暴露我们自己的窄接口**——这样既白嫖 Spring AI 的十几个 store 适配器，又不让 Spring AI 的类型泄漏进主系统 api。

---

## 4. 数据模型（pgvector，独立于记忆表）

### 4.1 知识块主表 `agentrt_knowledge_chunk`

**独立于 `agentrt_memory`/`agentrt_memory_atom`**，不混用。

| 列 | 类型 | 说明 |
|----|------|------|
| id | TEXT PK | chunk 唯一 id |
| doc_id | TEXT | 所属文档 id（父文档，small-to-big 用） |
| collection | TEXT | 知识集合/库名 |
| workspace_scope | TEXT | 隔离键，复用记忆系统语义（§9.4），global/'' 表示全局 |
| seq | INT | chunk 在文档内顺序 |
| content | TEXT | chunk 正文 |
| context_prefix | TEXT | contextual chunking 生成的上下文前缀（可空） |
| embedding | vector(1024) | bge-m3 维度，可空（降级时为空，走 BM25） |
| token_count | INT | 预估 token |
| metadata | JSONB | 结构化标签：疾病/科室/阶段/来源/章节等 |
| source_uri | TEXT | 溯源定位 |
| content_hash | TEXT | 去重 |
| status | TEXT | active / archived |
| created_at / updated_at | TIMESTAMPTZ | |

**索引**：
- HNSW：`USING hnsw (embedding vector_cosine_ops)`（参照现有 `MemoryMapper.ensureEmbeddingIndex()` 的写法，复用范式）。
- 全文/中文：`GIN(to_tsvector('simple', content))` + 视情况 `pg_trgm`；中文走 jieba 分词列或 trigram（与 `find/engine` 的 jieba 一致）。
- 过滤：`(collection, workspace_scope, status)` 复合索引。

### 4.2 文档父表 `agentrt_knowledge_doc`（small-to-big / 溯源）

| 列 | 类型 | 说明 |
|----|------|------|
| doc_id | TEXT PK | |
| collection / workspace_scope | TEXT | |
| title / source_uri | TEXT | |
| full_text_ref | TEXT | 原文存储引用（大文本不进 chunk 表） |
| metadata | JSONB | 文档级标签 |
| ingested_at | TIMESTAMPTZ | |

> **维度配置化**：`vector(1024)` 不要硬编码，建表时按 `RagEmbedder.dimension()` 渲染（换模型换维度时不返工）。`ensureSchema(dimension)` 负责。

### 4.3 与记忆表的边界（再强调）

- 记忆 atom（≤300 字、对话驱动、衰减）→ 留在 `agentrt_memory*`，本模块不碰。
- 知识 chunk（文档驱动、可大、不衰减、可引用）→ 本模块 `agentrt_knowledge_chunk`。
- 记忆设计 §2.3「项目画像按章切块 embedding」——**那是记忆系统自己的事**，本模块不接管；但若将来要把画像章节也走统一 RAG 检索，通过 `RagService.ingest` 以独立 collection 接入即可（解耦点已留好）。

---

## 5. 摄入管线（ingestion）

**写侧，与检索侧物理分离**（2026 解耦最佳实践）。线性流水，每步一个可替换零件：

```
DocumentSource
   │ ① Reader      解析为 ParsedDocument（纯文本 + 文档级 metadata）
   ▼
ParsedDocument
   │ ② Chunker     固定大小 + overlap 切块（默认 ~500 token / overlap ~80）
   ▼
List<Chunk>
   │ ③ Contextualizer  （可选, 默认开）给每块用 LLM 生成≤1句上下文前缀，写入 context_prefix
   ▼                     （Anthropic contextual retrieval，降低检索失败率）
   │ ④ Embedder     embedBatch(content_with_prefix) → float[]，真批量
   ▼
   │ ⑤ VectorStore.upsert  写 chunk 表 + 父 doc 表
   ▼
IngestResult
```

### 5.1 各步约束

| 步 | 实现要点 |
|----|----------|
| ① Reader | Phase 1 先支持 **纯文本 / Markdown**（最常见、零依赖）。PDF/docx 列 Phase 2，用独立 `RagDocumentReader` 实现，不在 Phase 1 引重依赖。可借 Spring AI `DocumentReader` 系列。 |
| ② Chunker | 默认 `FixedSizeChunker`：按 token 切 + overlap，**不做 semantic chunking**（调研结论：成本不抵收益）。chunk 不跨越 Markdown `##` 标题边界（呼应记忆设计 §2.3 按章思想）。 |
| ③ Contextualizer | 用主系统已有的 LLM provider（Spring AI `ChatClient`）。批量、可关（`contextual.enabled=false`）。失败不阻断摄入——降级为无前缀。 |
| ④ Embedder | **必须真批量**（一次 HTTP 多条 input）。修正现有 `EmbeddingService.batchEmbed` 的逐条串行缺陷（`base/service/EmbeddingService.java:117`，本模块不复用它，独立实现）。embedding 不可用时 chunk 仍入库（embedding 列空），检索期走 BM25 兜底。 |
| ⑤ Upsert | 按 `content_hash` 去重；同 docId 重新摄入先 `deleteByDoc` 再写（幂等）。 |

### 5.2 摄入触发方式

- **管理端/批处理调用** `RagService.ingest(...)`（jvcc 管理控制台未来对接 `agentcc_knowledge_base`，见原 V6 migration 预留字段）。
- **本期不做** Agent 运行时内自动摄入（避免和对话流程耦合）。Agent 只**消费**检索，不负责喂文档。

---

## 6. 检索管线（retrieval）

**读侧**。对齐记忆设计 §10 的 hybrid 配置（`vectorWeight 0.7 / bm25Weight 0.3 / mergeMode union / fallbackMode bm25_only`）：

```
RagQuery
   │ ① QueryTransformer  （可选）多轮对话 query 补全/改写；默认透传
   ▼
   ├──────────────┬───────────────┐
   │ ② 向量召回     │ ② BM25 召回     │   两路并行，各取 topK×3 候选
   │ Embedder      │ LexicalRetriever│
   │ +VectorStore  │ (PG 全文/jieba) │
   ▼              ▼               │
   │ ③ RRF 融合（k=60）            │   ← 默认用 RRF，不用裸加权
   ▼                              │      （裸 score 跨路量纲不一致，调研结论）
   │ ④ Reranker（可选, HYBRID_RERANK 模式）cross-encoder 精排
   ▼
   │ ⑤ minScore 过滤 + TopK 截断    ← 修正现有 memory 检索 minScore 失效问题
   ▼
   │ ⑥ small-to-big（可选）命中小块 → 取父 doc 相邻块拼上下文
   ▼
List<KnowledgePassage>（带 score + sourceUri 溯源）
```

### 6.1 三种模式（`RetrieveMode`）

| 模式 | 路径 | 用途 |
|------|------|------|
| `VECTOR_ONLY` | 仅 ②向量 → ⑤ | 最快，baseline |
| `HYBRID` | ②双路 → ③RRF → ⑤ | **默认**，对齐记忆设计 §10 |
| `HYBRID_RERANK` | + ④重排 | 质量最高，rerank provider 就绪时启用 |

### 6.2 复用既有资产（不要重写）

- **RRF 融合**：`find/engine/L5MergeStrategy.java` 的 `RRF`（k=60）**逻辑正确**，可抽取/参照，不要另写一份。
- **jieba 分词**：`pom` 已有 `jieba-analysis 1.0.3`，BM25 路分词复用。
- **向量字符串转换**：参照 `base/mybatis/VectorTypeHandler.java`（float[] ↔ `[0.1,0.2,...]`）。
- **HNSW 建索引 SQL**：参照 `MemoryMapper` 的 `ensureEmbeddingIndex`。

### 6.3 降级链（对齐记忆设计 §10 fallbackMode）

```
embedding 可用 → HYBRID/HYBRID_RERANK
embedding 不可用 → 自动降级 bm25_only（纯 BM25），不报错、不空返
向量库空/无命中 → 返回空列表（不编造），调用方自行决定是否提示
```

---

## 7. 配置模型

挂在 `AgentRTProp` 下，新增 `agentrt.rag.*`（与记忆设计 §10/§12 的 `memory.embedding`/`knowledge` 命名对齐、不冲突）：

```yaml
agentrt:
  rag:
    enabled: true                  # 总开关（对齐记忆设计 §12 knowledge.ragEnabled）
    default-mode: hybrid           # vector_only | hybrid | hybrid_rerank
    top-k: 8
    min-score: 0.3                 # 相关度阈值，低于不返回

    embedding:
      provider: bge                # 选 spi 实现，@ConditionalOnProperty 切换
      model: bge-m3
      dimension: 1024
      base-url: http://localhost:8090/v1
      batch-size: 32

    store:
      provider: pgvector           # pgvector | qdrant(远期)
      schema: agentrt              # 复用主库 schema

    search:                        # 对齐记忆设计 §10
      vector-weight: 0.7
      bm25-weight: 0.3
      merge-mode: rrf              # rrf | union | weighted
      fallback-mode: bm25_only

    chunk:
      size-tokens: 500
      overlap-tokens: 80
      contextual:
        enabled: true              # contextual chunking
        max-prefix-tokens: 80

    rerank:
      enabled: false               # cross-encoder，provider 就绪再开
      provider: bge-reranker
      base-url: http://localhost:8091/rerank
      top-n: 5
```

> **provider 多实例**（记忆设计 §10 的 providers 列表）：用 `agentrt.rag.embedding.provider=bge|openai|ollama` 选一个激活实现。多 provider 同时在线/路由列为远期，本期单 provider 可切换即可。

---

## 8. 自动装配与 provider 切换（沿用项目范式）

完全照搬 `auto/configure/MemoryServiceAutoConfiguration.java` 的写法：

```java
@AutoConfiguration
@ConditionalOnProperty(prefix = "agentrt.rag", name = "enabled", havingValue = "true")
public class RagAutoConfiguration {

    @Bean @ConditionalOnMissingBean
    RagService ragService(RagEmbedder e, RagVectorStore s, RagLexicalRetriever l,
                          RagReranker r, RagProperties p) { ... }

    // embedding provider 切换
    @Bean @ConditionalOnProperty(prefix="agentrt.rag.embedding", name="provider", havingValue="bge", matchIfMissing=true)
    RagEmbedder bgeEmbedder(RagProperties p) { ... }   // 包装 Spring AI EmbeddingModel

    @Bean @ConditionalOnProperty(prefix="agentrt.rag.embedding", name="provider", havingValue="openai")
    RagEmbedder openAiEmbedder(...) { ... }

    // store provider 切换
    @Bean @ConditionalOnProperty(prefix="agentrt.rag.store", name="provider", havingValue="pgvector", matchIfMissing=true)
    RagVectorStore pgVectorStore(...) { ... }

    // reranker：默认 no-op，开关开了才换 cross-encoder
    @Bean @ConditionalOnMissingBean
    RagReranker noopReranker() { return (q, c, n) -> c; }
    @Bean @ConditionalOnProperty(prefix="agentrt.rag.rerank", name="enabled", havingValue="true")
    RagReranker bgeReranker(RagProperties p) { ... }
}
```

注册到 `agentrt-rag/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（独立于主模块的 imports 文件）。

---

## 9. 与主系统的接缝点（唯一允许的主系统改动）

**只有以下 4 处**，且都是"新增"不是"改写"。

### 9.1 工具注册（接缝 A）

`chat/tools/ToolRegistry.java:120` 的 `registerMemoryTools` 旁边，新增并联一个 `registerKnowledgeTools`：

```java
// ToolRegistry.java，仿照 registerMemoryTools（:120-128）
private static void registerKnowledgeTools(List<AgentTool> tools) {
    if (!RagToolSupport.isEnabled()) return;        // agentrt.rag.enabled 守门
    tools.add(new KnowledgeSearchTool());            // 来自 agentrt-rag.tool 包
}
// 在 initToolCallbacks 列表里加一行 registerKnowledgeTools(tools);
```

`KnowledgeSearchTool` 继承 `AbstractAgentTool`，`@Tool(name="knowledge_search")`，内部调 `RagService.retrieve(...)`。**这正是记忆设计 §7.8 点名的「knowledge_search 包装 RAG」**。工具 prompt 双语，参照 `tools/mem/MemorySearchTool.java`。

### 9.2 上下文注入（接缝 B）

`chat/loop/TurnPromptBuilder.java:59-63` 现在注入 `<memory_preload>`。**按记忆设计 §7.1/§11，Knowledge 优先级高于 Memory**，所以在 memory preload **之前**插入一个 `<knowledge>` 块（step=1）：

```java
// TurnPromptBuilder，memory preload 之前
if (RagService.INSTANCE != null && step == 1) {
    String kn = loadKnowledge(sessionId, userQuery, scope);   // 调 RagService.retrieve
    if (kn != null && !kn.isEmpty()) aiMessages.add(new SystemMessage(kn));
}
// 然后才是现有的 memory preload（保持不动）
```

> 注入顺序体现优先级链：`<knowledge>` 在前、`<memory_preload>` 在后。token 预算与记忆 preload 分池（见记忆设计 §15 开放问题 3，本期分池，各自上限）。

### 9.3 依赖与装配（接缝 C / D）

- `agt2java/pom.xml` 新增 `agentrt-rag` 依赖（接缝 C）。
- `ihs_agtjava/pom.xml` 聚合 `<modules>` 加 `agentrt-rag`（接缝 D）。

### 9.4 workspace 隔离（复用，非新增）

检索/摄入的 `workspaceScope` 由调用方传入，值的来源**复用记忆系统的 `MemoryWorkspaceScope.resolve(agent, sessionDirectory)`**（记忆设计 §3.2）。`agentrt-rag` 不 import 该类，由接缝 B 处取到 scope 字符串后作为参数传进 `RagQuery`。

---

## 10. 评估与验收

### 10.1 评估体系（检索与生成分离，调研结论）

| 维度 | 指标 | 工具/做法 |
|------|------|----------|
| **检索质量** | recall@k、nDCG@k、MRR | 建带标注黄金集（query→相关 chunk），离线跑。可参照 `find/bench` 的 eval 框架范式 |
| **生成质量** | faithfulness（是否被检索内容支撑）、answer relevancy | LLM-as-judge；Spring AI 有 `Evaluator`（如 `RelevancyEvaluator`）可用 |

**原则**：先建评估集和 baseline（VECTOR_ONLY），每加一个增强项（hybrid / rerank / contextual）都用评估证明涨点，**不靠感觉堆技术**。

### 10.2 功能验收清单

1. **可摄入**：一篇 Markdown 经 `ingest` 后，chunk 表有数据、embedding 非空（embedding 服务在线时）。
2. **可检索**：`retrieve` 对相关 query 返回正确 chunk，score 降序，低于 `minScore` 不返回（**修正现有 memory 检索 minScore 失效**）。
3. **hybrid 生效**：关掉向量（embedding 不可用）能自动降级纯 BM25，不空返不报错。
4. **可切换**：改 `agentrt.rag.store.provider` / `embedding.provider` 配置，业务代码零改动仍可跑（核心验收项——"换零件不改业务"）。
5. **隔离**：不同 `workspaceScope` 的知识互不串。
6. **接入**：Agent 能通过 `knowledge_search` 工具拿到结果；step=1 的 `<knowledge>` 块出现在 prompt 且**位于 `<memory_preload>` 之前**。
7. **解耦**：主系统除 §9 四处接缝外，无任何对 `agentrt-rag` 内部类的 import。
8. **编译+测试**：摄入、检索各有单测；评估用例集可跑出 recall@k 数字。

---

## 11. 明确不做清单（防跑偏，看到也别写）

| 项 | 结论 | 理由 |
|----|------|------|
| OWL/SWRL 本体推理 | ❌ 本期不做 | 业界落地薄、维护贵；`RAG设计.md` 是远期愿景 |
| GraphRAG / 知识图谱多跳 / 社区摘要 | ❌ 本期不做 | 索引成本高；仅评估暴露多跳失败才上，且优先轻量属性图 |
| semantic chunking（按语义切） | ❌ 不做 | arXiv 实测成本不抵收益；固定大小+overlap 够用 |
| 自造抽象层替代 Spring AI | ❌ 不做 | 重复造轮子，丢失现成 store 适配器 |
| HyDE | ⏸ 暂不做 | 选择性收益，增延迟；评估需要再加 |
| 多 provider 同时在线/智能路由 | ⏸ 远期 | 本期单 provider 可切换即可 |
| 改写 `core/memory` / 记忆 atom 逻辑 | ❌ 禁止 | 协作项目，非本模块职责 |
| Agent 运行时内自动摄入文档 | ❌ 本期不做 | 摄入走管理端，避免和对话耦合 |

---

## 12. 分阶段任务清单

### Phase 1 — 最小可用闭环（本期核心，对齐记忆设计 §10）

> 目标：能摄入 Markdown、能 hybrid 检索、`knowledge_search` 接入 Agent、可切换 provider、有评估数字。

1. **建模块**：`agentrt-rag` 子模块 + pom + 聚合 pom 挂载（§2、接缝 C/D）。
2. **配置类**：`RagProperties`（§7），挂 `AgentRTProp`。
3. **数据层**：`agentrt_knowledge_chunk` + `agentrt_knowledge_doc` 建表 + HNSW/GIN 索引 + `ensureSchema(dimension)`（§4）。
4. **SPI + 默认实现**：`RagEmbedder`(bge, 真批量)、`RagVectorStore`(pgvector)、`RagChunker`(固定+overlap)、`RagLexicalRetriever`(PG 全文+jieba)、`RagReranker`(no-op)（§3.2）。
5. **摄入管线**：Reader(MD/纯文本) → Chunker → Embedder → upsert（§5）。
6. **检索管线**：向量+BM25 双路 → RRF(复用 L5) → minScore+TopK；降级链（§6）。
7. **门面 + 装配**：`RagService` 实现 + `RagAutoConfiguration` + imports（§3.1、§8）。
8. **接缝**：`KnowledgeSearchTool` + `registerKnowledgeTools`（接缝 A）；`TurnPromptBuilder` 注入 `<knowledge>`（接缝 B）（§9）。
9. **测试 + 评估**：摄入/检索单测 + 黄金集 recall@k baseline（§10）。

### Phase 2 — 质量增强（评估驱动，逐项验证涨点）

10. contextual chunking（§5 ③）。
11. cross-encoder reranker（bge-reranker，HYBRID_RERANK 模式）（§3.2、§6.1）。
12. small-to-big 父块拼接（§6 ⑥）。
13. PDF/docx Reader（§5 ①）。
14. 多轮 query 改写 QueryTransformer（§6 ①）。

### Phase 3 — 结构化/领域增强（业务需求驱动）

15. 结构化 metadata 过滤（疾病/科室/阶段标签），jvcc `agentcc_knowledge_base` 管理端对接。
16. 医疗 embedding 评估，必要时领域微调或医学本体（UMLS/SNOMED/ICD）做实体规范化。

### Phase 4 — 远期（仅评估证明必要才启用）

17. 轻量属性图 GraphRAG（跨文档多跳）。
18. `RAG设计.md` 的本体驱动检索（如业务明确需要临床决策规则）。

---

## 附录 A：已确认的现有代码事实（落地依据）

| 事实 | 位置 |
|------|------|
| Java 17 / Spring Boot 3.4.5 / spring-ai 1.1.7 | `agt2java/pom.xml` |
| 自动装配范式（@AutoConfiguration+@Conditional） | `auto/configure/MemoryServiceAutoConfiguration.java` |
| 装配注册文件 | `src/main/resources/META-INF/spring/...AutoConfiguration.imports` |
| 工具契约（AgentTool→Spring AI ToolCallback） | `tools/base/AgentTool.java` |
| 工具范式（@Tool + ToolInfo 双语） | `tools/mem/MemorySearchTool.java` |
| 工具注册点 | `chat/tools/ToolRegistry.java:120`（registerMemoryTools） |
| 上下文注入点 | `chat/loop/TurnPromptBuilder.java:59-63`（memory preload→SystemMessage） |
| embedding 配置现状 | `core/config/MemoryConfig.java:22`（EmbeddingConfig：bge-m3/1024/endpoint） |
| RRF 融合可复用 | `find/engine/L5MergeStrategy.java`（RRF, k=60） |
| 向量↔字符串转换 | `base/mybatis/VectorTypeHandler.java` |
| HNSW 建索引 SQL | `base/mapper/MemoryMapper.java`（ensureEmbeddingIndex） |
| jieba 分词依赖 | `agt2java/pom.xml`（jieba-analysis 1.0.3） |

## 附录 B：需 DeepSeek 落地前自行核对的不确定项

1. **Spring AI 1.1.7 精确签名**：`EmbeddingModel`/`VectorStore`/`Document`/`ChatClient`/`Evaluator` 的实际方法签名，以本机 classpath 为准（本文按公开 API 描述，未在本环境抓取官方文档全文）。
2. **是否已有 spring-ai pgvector starter**：若 `spring-ai-starter-vector-store-pgvector` 可直接用，`RagVectorStore` 默认实现可包它；否则沿用现有 MyBatis + `VectorTypeHandler` 手写 SQL 路线。
3. **聚合 pom 现状**：`ihs_agtjava/pom.xml` 当前是否已是 `<packaging>pom</packaging>` 聚合器，`<modules>` 怎么列。
4. **token 预算分池细节**：`<knowledge>` 与 `<memory_preload>` 的各自上限，与记忆设计 §7.6 协调（建议 knowledge ≤1500 tok，不挤占记忆 2000 tok 池）。
