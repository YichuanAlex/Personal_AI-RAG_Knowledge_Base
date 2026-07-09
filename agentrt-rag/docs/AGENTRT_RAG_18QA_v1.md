# AgentRT RAG 十八问标准答案 v1

> 唯一事实来源：`agentrt-rag/src/main/java/com/winning/ihs/agentrt/rag/**`
> 生成日期 2026-07-09。所有结论标注 [CODE FACT] / [INFERENCE] / [NOT PROVEN] / [UNKNOWN]。

全局已验证前提（贯穿十八问）：

1. [CODE FACT] 摄入全串行：`IngestionPipeline.execute` 内 `upsert(records)` 在 L272 一次性提交，此前必须 `readDocument`->`chunk`->`contextualize`->`embedBatch` 全部完成。
2. [CODE FACT] 默认检索模式 = `RetrieveMode.HYBRID`（RRF 融合）。来源：`QueryPlanner.plan` -> `resolveMode` 返回 `HYBRID`（L69-71），且 `queryPlanner.enabled=true`（RagProperties L393）。
3. [CODE FACT] 若 query 含医疗实体（科室/疾病/药名），`QueryPlanner` 强制 `HYBRID_RERANK`（L39-41）。但 `rerank.enabled=false`（默认）-> `NoopReranker`，不改序不崩溃。
4. [CODE FACT] `Rerank` 默认 `enabled=false`；`SmallToBig` 默认 `enabled=false`；`QueryTransformer` 默认 `enabled=false`。
5. [CODE FACT] `fetchK = topK * 3`（RetrievalPipeline L109，默认 topK=8 -> 24）。进入两路 SQL 的 `LIMIT`。
6. DOCUMENTATION MISMATCH：`RagProperties.vectorWeight=0.7 / bm25Weight=0.3` 与 `mergeMode=rrf` 在 RRF 路径**未被使用**；`RetrievalPipeline.rrfFuse` 硬编码 `new double[]{1.0,1.0}`（L253）。
7. DOCUMENTATION MISMATCH：词法路命名为 "BM25"（配置 `bm25Weight`、`RetrieveMode.BM25_ONLY`），但真实实现是 PostgreSQL FTS `ts_rank`，**不是 BM25**。
8. [CODE FACT] HNSW 索引 DDL 无 `m`/`ef_construction`；全代码**无 `SET hnsw.ef_search`**。
9. [CODE FACT] `Embedding.batchSize=32` 在 `BgeEmbedder` 中**从未被读取**（死配置）。

---

# Q1 — 600 页 PDF 从上传到第一条 chunk 写入 PostgreSQL 的真实调用链

## 一句话答案
当前实现**必须等待全文 parse + chunk + embed 完成后，才在 `IngestionPipeline.execute` 末尾一次性 `upsert`**（L272），**不存在第一条 chunk 提前写入**；所谓"先落库第一批"在当前代码里不成立。整条链路：Java 调 ParserEngine（HTTP 到外部 Python pipeline）-> 回 Java 建树切块 -> Java 调 LLM（Contextualizer，可选）-> Java 调 SiliconFlow embedding API -> Java 一次 JDBC 批提交到 PostgreSQL。

## 白话理解
600 页 PDF 的 rawBytes 上传后，JVM 里先被整份发给 Python 解析服务（PaddleOCR-VL），返回全部 `DocumentBlock`。然后 Java 在内存里把 blocks 建树、切块、可选调 LLM 写前缀、整批调 embedding API 拿到全部向量，最后才把所有 `VectorRecord` 在一个事务里 `INSERT`。期间**没有任何 chunk 落到数据库**——要么全成，要么（embedding 失败）带着 null 向量全量 upsert 降级 BM25-only。

## 真实源码调用链
```
DefaultRagService.ingest (api)
↓
IngestionPipeline.execute(IngestRequest)            L94
↓
readDocument(source, docId)                         L101  (Java)
  ├─ detectMime(rawBytes)  Tika                    L355  (Java)
  ├─ parserEngineRegistry.resolveByMime(mime)      L358  (Java)
  ├─ engine.parse(rawBytes,...)  -> PaddleOcrVlEngine.parse  L362 (Java)
  │     └─ callPipelineStream -> HTTP POST pipelineUrl+/parse-stream  (HTTP->Python)
  │           └─ Python paddleocr pipeline :8128  (外部进程,版面+VL)
  │           └─ 返回 ParsedArtifact(全部 blocks)  (跨进程序列化)
  └─ qualityGate.inspect(artifact)                 L364  (Java)
↓
chunker.chunk(artifact, chunkOpts)                 L133  HierarchicalChunker (Java,纯内存)
  └─ buildSectionTree -> flattenSection -> mergePeerChunks -> assignParentChild
↓
contextualizer.contextualize(chunks, title)        L166  (Java->LLM HTTP,可选)
↓
embedder.embedBatch(texts)                          L199  BgeEmbedder (Java->SiliconFlow HTTP)
↓
vectorStore.upsert(records)                         L272  PgVectorStore (Java->JDBC->PostgreSQL)
  └─ upsertDoc + upsertChunk, 单事务 commit          L62-64
```
阶段归属：
- Java：readDocument、chunk、contextualize、embedBatch 调用、upsert 组装
- Python：PaddleOCR-VL pipeline（外部 HTTP 服务）
- HTTP：pipeline `/parse-stream`、embedding `/v1/embeddings`、Contextualizer 的 ChatClient
- 模型推理：PaddleOCR-VL（解析）、Contextualizer LLM（前缀）、BGE-M3（embedding）
- DB IO：仅 `upsert` 一处

## 关键源码
- `IngestionPipeline.java:272` `vectorStore.upsert(records);` —— 唯一写库点，位于方法末尾。
- `IngestionPipeline.java:130-140`：先 `chunker.chunk` 拿全部 `hChunks`，再 `chunks`，**全部就绪后**才进 embed。
- `IngestionPipeline.java:198-205`：embedBatch 抛异常则 `embeddings` 全置 null，仍继续到 upsert（降级 BM25-only），**不会提前写**。

## 正式机制
linear ingestion pipeline；single transactional bulk upsert；no streaming / no incremental commit. Parser path 是 external-process HTTP delegation，不是 JVM 内推理。

## 复杂度与规模
- 时间：parse（外部，~分钟级/600页）-> chunk O(n·d) -> embed O(n batch) -> upsert O(n) 单事务。
- 空间：见 Q2。
- 瓶颈：外部 Python pipeline（模型推理/网络）、embedding API（网络/模型）、单事务写库（DB）。
- 适用：10页~数千页均串行；百万 chunks 时单 upsert 事务会撑大。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| paddle-ocr-vl.maxPages | 200 | 更多页解析 | 截断 | 大文档覆盖/超时 |
| embedding dimension | 1024 | — | — | 向量体积 |
| chunk.sizeTokens | 500 | 少批 | 多批 | embed 次数/上下文 |

## 当前实现会被什么打穿
**Failure case**：600 页扫描 PDF 且 PaddleOCR-VL 未启用（`paddle-ocr-vl.enabled=false` 默认）。
失败链：`resolveByMime` 命中 engine 但 `available=false` -> 降级 `ReaderRegistry`（Tika）-> 丢表格/图片 -> `qualityGate` 可能 `REJECTED` -> `readDocument` 返回 null -> `execute` 直接返回 failed（L103-109），**零 chunk 写入**。

## 当前有没有证据证明
- Test: `RagEvalBaselineTest` 有 golden query 框架（非本问）
- Benchmark: `OmniDocBenchParserBenchmarkTest`（解析质量，非摄入链路）
- Metric: NOT PROVEN（无"首 chunk 延迟"指标）
- Production evidence: NOT PROVEN

## 我应该怎么回答算法工程师
30秒版：当前是线性全串行摄入，parse->chunk->embed 全做完才在 `IngestionPipeline` 末尾一次性 `upsert`，没有流式提前落库；PDF 走外部 Python pipeline HTTP，embedding 走 SiliconFlow，最后单事务写 PG。
2分钟版：入口 `IngestionPipeline.execute`，先 `readDocument`（Tika 探 MIME -> ParserEngineRegistry 解析，600页 PDF 默认走 PaddleOCR-VL 的 `/parse-stream` 到 Python，返回全部 blocks），再 `HierarchicalChunker.chunk` 纯内存建树切块，可选 `Contextualizer` 调 LLM 写前缀，`embedBatch` 整批调 BGE-M3，最后 `vectorStore.upsert` 单事务提交。任一步失败都不提前写库。

## 记忆卡
机制：全串行单一事务 upsert，无流式
瓶颈：外部 pipeline / embedding API / 单事务写
旋钮：maxPages、dimension、sizeTokens
失败：pipeline 不可用->降级 Tika 丢结构->gate 拒绝->零写入
证据：NOT PROVEN

---

# Q2 — 600 页 PDF 处理时哪些阶段同时持有整篇 raw bytes / 全部 blocks / 全部 chunks / 全部 embeddings

## 一句话答案
[CODE FACT] 峰值内存出现在 `IngestionPipeline.execute` 的 L193–272 区间：此时 **rawBytes、ParsedArtifact.blocks、ParsedDocument 全文、hChunks、chunks（内容被复制两次）、texts、embeddings、records 全部同时驻留 JVM**；其中 chunk 内容被**至少复制 3 份**（hChunks / Chunk / VectorRecord），这是峰值 RAM 主因。

## 白话理解
一个 600 页 PDF 解析后，blocks 列表（每页若干块）全在内存；接着 `hChunks` 持有每个块的 content 字符串；`chunks = hChunks.map(toChunk)` 又复制一份 content（L140）；`texts` 再拼 `prefix+"\n"+content`（L193-195，第三份）；`embeddings` 是 2000×1024 float（约 8MB/2k chunks）；`records` 再持有一份 content+embedding（L252）。到 L272 upsert 前，这几份叠加。

## 真实源码调用链（对象生命周期）
```
rawBytes      : source.rawBytes()  -> readDocument 全程引用, 直到 execute 结束才 GC (L353)
ParsedArtifact: engine.parse 返回, blocks() 全量持有 (L111,130)
ParsedDocument: toLegacyWithBlockMeta(gated) 全文 content 字符串 (L370)
hChunks       : chunker.chunk -> List<HierarchicalChunk> 持 content (L133)
chunks        : hChunks.map(HierarchicalChunk::toChunk) -> 复制 content (L140)  <- 第2份
texts         : chunks.map(c -> prefix+"\n"+content) -> 第3份 content (L193-195)
embeddings    : embedder.embedBatch(texts) -> List<float[]> (L199)
records       : new VectorRecord(..., c.content(), emb, ...) 第3+份 content (L212-269)
upsert(records) : 单事务, 全部 records 缓冲至 commit (L272)
```

## 关键源码
- `IngestionPipeline.java:140` `List<Chunk> chunks = hChunks.stream().map(HierarchicalChunk::toChunk).toList();` —— 内容与 hChunks 重复。
- `IngestionPipeline.java:193-195` `texts = chunks.map(c -> (prefix+"\n") + c.content())` —— 再拼一份。
- `IngestionPipeline.java:252-269` `new VectorRecord(... c.content() ... emb ...)` —— records 再持 content+embedding。
- `PgVectorStore.java:59-64` `c.setAutoCommit(false); for r: upsertDoc; for r: upsertChunk; c.commit();` —— 全量在事务缓冲。

## 正式机制
in-memory duplication of chunk content across three object graphs；single batched JDBC transaction（无分批 flush）。无流式/背压。

## 复杂度与规模
- 空间（峰值）：`blocks + 3×Σchunk_content + embeddings(4KB×N) + records`。600页约数千 chunks -> 内容复制 3 份是主项；embeddings 仅 8MB/2k。
- 瓶颈：RAM（内容三重复制）、DB 单事务（写放大/VACUUM）。
- 10页：无压力。600页：数千块，RAM 数 MB~数十 MB。10万 chunks：embeddings 400MB + 内容复制可能 GB 级。100万：实务上会 OOM 或事务超时。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| chunk.sizeTokens | 500 | 块更少->复制少 | 块更多->复制多 | RAM峰值 |
| (无) 流式 flush | 无 | — | — | 当前无分批写 |

## 当前实现会被什么打穿
**Failure case**：单文档 100 万 chunks 摄入。失败链：embeddings 400MB + 内容三重复制 -> Old Gen 涨 -> 单事务 commit 缓冲同样大 -> 长事务/连接超时/GC pause -> 摄入失败或超时。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN（无大文档内存压测数据）

## 我应该怎么回答算法工程师
30秒版：峰值在 upsert 前，chunk 内容被 hChunks、Chunk、VectorRecord 三处复制，叠加 embeddings 和全文 blocks，单事务提交无流式 flush，大文档会因内存三重复制+长事务出问题。
2分钟版：见调用链。最关键是 L140/L193/L252 三处 content 复制，加上 L59 `autoCommit=false` 全量缓冲到 commit。若要扛大文档，应改为分批评分 flush 并避免 content 多份持有。

## 记忆卡
机制：内容三重复制 + 单事务缓冲
瓶颈：RAM（复制）/ DB（长事务）
旋钮：sizeTokens；缺流式 flush
失败：百万 chunks->内存/事务打穿
证据：NOT PROVEN

---

# Q3 — HierarchicalChunker "建树"到底怎么建

## 一句话答案
[CODE FACT] 所谓"建树"是 **JVM 内依据 `DocumentBlock.headingPath`（或派生 heading 栈）做确定性字符串匹配的树插入**，O(n·平均深度)；**不调 LLM、不做语义比较、不调用任何模型**。它与"LLM 给每个文件建知识树 1~2 小时"是两种完全不同的算法——后者是模型推理，前者是内存数据结构操作。

## 白话理解
解析出的 blocks 已经带 `headingPath`（如 `[第一章, 1.1 节]`）。代码按 `order` 排序后逐个扫：遇到 HEADING 就沿 path 在 `SectionNode` 树里逐层找/建子节点（按 heading 文本相等匹配），普通块挂到当前 section 的 `contentBlocks`。整棵树在内存里几毫秒建完，跟 LLM 无关。

## 真实源码调用链
```
HierarchicalChunker.chunk(artifact, options)        L29
↓
buildSectionTree(blocks, options)                    L40,L80
  ├─ blocks.filter(REJECTED).sort(order)            L81-84
  ├─ deriveHeadingPaths(ordered)                    L87,L120  (用 block.headingPath 或 heading 栈)
  ├─ findOrCreateSection(root, path, block)          L97,L141  (HEADING 时)
  │     └─ 逐层 findChildByHeading (文本相等) -> 缺则 new SectionNode
  └─ flattenTree -> List<SectionNode>
↓
flattenSection(section, ...)                         L45,L174  (树->chunks)
↓
mergePeerChunks(...)                                 L51,L341
↓
assignParentChild(...)                               L55,L397
```

## 关键源码
- `HierarchicalChunker.java:141-154` `findOrCreateSection`：遍历 path 每项，`findChildByHeading` 用 `heading.equals(child.headingBlock.text())`（L158，纯字符串相等），无则 `new SectionNode` 挂为子。
- `HierarchicalChunker.java:120-139` `deriveHeadingPaths`：若 block 自带 headingPath 直接用；否则维护 `headingStack`（遇 HEADING 压栈）。
- `HierarchicalChunker.java:96-106`：HEADING->建树；HEADER/FOOTER->root；其他->当前 section。

## 正式机制
deterministic tree construction from pre-computed heading paths；string-equality node lookup；no LLM / no semantic similarity / no embedding. 与 LLM-knowledge-tree 的 generative 方法本质不同。

## 复杂度与规模
- 时间：排序 O(n log n) + 遍历建树 O(n·d)（d=平均 path 深度）。600页：毫秒级。
- 空间：O(n) 节点（SectionNode 持有 contentBlocks 引用，不复制 block 内容）。
- 瓶颈：CPU（微量）。无模型推理。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| keepHeaderFooterBlocks | true | 头尾成块 | 丢弃 | 结构/RAM |
| hierarchicalEnabled | true | 建树 | 退化 FixedSize | 结构感知 |

## 当前实现会被什么打穿
**Failure case**：解析器未产出 headingPath 且标题不规范（如 PDF 标题无样式）。失败链：`deriveHeadingPaths` 退化为空栈 -> 所有块归 root -> 退化为"一整段"-> 超长 forced split -> 边界切碎。

## 当前有没有证据证明
- Test: `HierarchicalChunker` 单测（存在但未细读）
- Benchmark / Metric / Production：NOT PROVEN

## 我应该怎么回答算法工程师
30秒版：建树是纯内存字符串匹配——按 block.headingPath 在 SectionNode 树里逐层查找/创建子节点，O(n·深度)，不调模型，和 LLM 知识树无关。
2分钟版：见 `buildSectionTree`/`findOrCreateSection`。blocks 先按 order 排序，HEADING 触发 `findOrCreateSection`，用 `heading.equals(text)` 找子节点，普通块挂当前 section。整过程确定性、无语义比较。

## 记忆卡
机制：headingPath 字符串匹配建树，无LLM
瓶颈：无（CPU微量）
旋钮：keepHeaderFooter、hierarchicalEnabled
失败：无 headingPath->退化为整段
证据：NOT PROVEN

---

# Q4 — DocumentBlock 在什么条件下 保持完整 / 与 peer merge / 被 forced split / 变 parent / 变 child

## 一句话答案
[CODE FACT] 保持完整 = 该 section 合并文本 `<= maxChars`（=maxTokens×3=2400 字符，L36,244）；forced split = `> maxChars` 走 `while` 循环按 `findBreakPoint` 切并回退 `overlapChars`（L253-269）；与 peer merge = `mergePeerChunks` 中 headingPath 完全相等且合并后 `<= maxTokens`（L372-376）；变 parent/child = `assignParentChild` 按 `chunkLevel` 串接（L397-440）。表格单独按行切并重复表头；公式当作文本块；列表当作普通文本块。

## 白话理解
一个 section 的全部块拼成一段文本。短（≤2400字符）就一个 chunk 完整保留。太长就强制切几段，段与段之间重叠 288 字符（12%）。相邻两个 chunk 若属于同一标题路径且拼起来不超 800 token，就合并。最后按层级（chunkLevel）把深一层 chunk 的 `parentChunkId` 指向浅一层。

## 真实源码调用链
```
HierarchicalChunker.chunk
↓
flattenSection -> flushTextGroup                       L174,L220
  ├─ textLen<=maxChars -> 单 chunk (保持完整)          L244-251
  └─ else while(start<len) 切 + overlapChars 回退      L253-269  (forced split)
processTable                                         L274  (表格按行切+重复表头)
↓
mergePeerChunks                                       L341  (同 headingPath 且 <=maxTokens -> 合并)
↓
assignParentChild                                     L397  (chunkLevel 决定 parent/child)
```

## 关键源码
- `HierarchicalChunker.java:244` `if (textLen <= maxChars)` -> 完整 chunk。
- `L253-269` `while (start < textLen)` 切，结束点 `findBreakPoint` 找句号/换行，`start = end - overlapChars`。
- `L372-376` `canMerge`：`listEquals(headingPath) && estimateTokens(a+b) <= maxTokens`。
- `L404-408` `assignParentChild`：`level>0 && parentByLevel[level-1]` 存在 -> `parentId`；同时把自身 id 写进 parent 的 `childrenChunkIds`。

## 各类块
- 超长普通文本：forced split（L253）。
- 3000 token 表格：>maxChars -> `processTable` 按行切，每行累计超 `maxChars` 另起一组，若 `repeatTableHeader` 重复首行（L284-336）。
- 列表：`BlockType.TEXT`（或对应），走普通 `flushTextGroup`。
- 公式：`EQUATION`，markdown=text（PaddleOcrVlEngine L175），作文本并入。

## 正式机制
size-constrained chunking with overlap backoff；peer merge by exact heading-path equality + token budget；hierarchical parent/child by level. 无语义切分。

## 复杂度与规模
- 时间 O(n)；空间 O(n)。
- 瓶颈：无（CPU 微量）。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| chunk.sizeTokens | 500 | 块更大更少 | 块更小更多 | Recall/上下文 |
| maxTokensHardLimit | 800 | 少 forced split | 多切 | 边界完整性 |
| forcedSplitOverlapRatio | 0.12 | 重叠多->上下文好 | 少->省索引 | 边界/RAM |
| repeatTableHeader | true | 表可读 | 丢表头 | 表格召回 |

## 当前实现会被什么打穿
**Failure case**：一个 section 内 headingPath 相同但语义跳跃很大的两块（如"定义"和"禁忌症"同属一节）。失败链：mergePeerChunks 因 headingPath 相等且未超预算而合并 -> 异质内容塞进一个 chunk -> embedding 语义模糊 -> 召回漂移。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN

## 我应该怎么回答算法工程师
30秒版：完整/切/合/层级全由字符长度与 headingPath 字符串相等决定——短则完整，长则按句切并重叠回退，同路径且未超预算则合并，层级靠 chunkLevel 串 parent/child，不调模型。
2分钟版：见 `flushTextGroup`/`mergePeerChunks`/`assignParentChild`。阈值 `maxChars=2400`、overlap=288、`maxTokens=800` 都是常量+配置驱动。

## 记忆卡
机制：长度+headingPath字符串相等决定切/合/层级
瓶颈：无
旋钮：sizeTokens/maxTokensHardLimit/overlapRatio/repeatTableHeader
失败：同路径异质块被合并
证据：NOT PROVEN

---

# Q5 — tokenCount 到底怎么算，是否真 tokenizer

## 一句话答案
[CODE FACT] tokenCount = `max(1, text.length() / 3)`（chars/3，`HierarchicalChunker.estimateTokens` L463-466、`FixedSizeChunker` L17,95）。**没有调用 BGE-M3 真实 tokenizer**，是长度启发式。30% 误差主要传播到：chunk 硬上限判断、merge 决策、DB 存的 `token_count`、Contextualizer 的 `maxPrefixTokens*3`；**不影响 embedding 输入（整段发送）也不影响 reranker（按 1500 字符截断）**。

## 白话理解
代码把"1 token ≈ 3 字符"当真理。一个 3000 字块估成 1000 token。这个估值只用于"要不要切""能不能合并"等内部决策，真正喂给 BGE-M3 的是原始整段文本（模型自己 tokenizer），reranker 截断是按字符不是 token。

## 真实源码调用链
```
estimateTokens(text) -> text.length()/3        HierarchicalChunker L463
  ↑ 被 flushTextGroup / processTable / mergePeerChunks 调用
  ↑ maxTokens = options.effectiveMaxTokens() (硬上限 800)
embedBatch(texts)                             IngestionPipeline L199 -> 原始整段, 无 token 截断
BgeReranker: c.length()>1500? substring(0,1500)  (字符截断, 非 token)  BgeReranker L54
```

## 关键源码
- `HierarchicalChunker.java:463-466` `return Math.max(1, text.length() / CHARS_PER_TOKEN);` CHARS_PER_TOKEN=3。
- `IngestionPipeline.java:193-195` embed 输入是 `prefix+"\n"+content` 整段，无 token 限制。
- `BgeReranker.java:54` `c.length() > 1500 ? c.substring(0, 1500)` —— 字符。

## 误差 30% 传播
- hard limit（maxTokensHardLimit=800）：估小则更早 forced split，估大则更晚 -> 块尺寸偏差 ~30%。
- merge 决策（canMerge <=maxTokens）：估小易合，估大易不合。
- DB `token_count`：存的是估计值，下游若按它做预算会偏。
- LLM context（Contextualizer maxPrefixTokens*3）：前缀截断用字符换算。
- **不传播到**：embedding（整段）、reranker（字符截断）。

## 正式机制
length-based token heuristic（chars/3）；not subword tokenizer；not model-aligned. 中文 1.5 字/token、英文 4 字/token，均值 3 是折中（FixedSizeChunker 注释 L16）。

## 复杂度与规模
- 成本：O(text length) 除法，可忽略。
- 瓶颈：无。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| CHARS_PER_TOKEN | 3 | 估小->早切 | 估大->晚切 | 切块尺寸精度 |

## 当前实现会被什么打穿
**Failure case**：中英混排或代码块（英文占比高，实际 ~4 字/token）。失败链：chars/3 高估 token 数 30%+ -> 过早 forced split -> 语义切碎 -> 跨块信息丢失。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN（无 tokenizer 对齐误差实测）

## 我应该怎么回答算法工程师
30秒版：tokenCount 是 chars/3 启发式，没用真 tokenizer；只影响切块和合并决策，embedding 和 reranker 都不依赖它。
2分钟版：见 `estimateTokens`。硬上限、merge、DB 字段都吃这个估值；但 embedding 吃整段原文，reranker 按 1500 字符截断，所以 30% 误差主要污染的是"切多大/合不合"这两件事。

## 记忆卡
机制：chars/3 启发式，非真tokenizer
瓶颈：无
旋钮：CHARS_PER_TOKEN
失败：中英混排高估->过早切
证据：NOT PROVEN

---

# Q6 — overlap 到底多少，只用于 forced split 还是所有 chunk

## 一句话答案
[CODE FACT] 默认 hierarchical 路径：`overlapChars = maxChars × forcedSplitOverlapRatio` = 2400 × 0.12 = **288 字符**（`HierarchicalChunker` L37），且**仅用于 forced split 的回退**（`start = end - overlapChars`，L266）；正常 ≤maxChars 的 chunk **无 overlap**。`overlapTokens=80` 只在 hierarchical 关闭走 `FixedSizeChunker` 时生效（80×3=240 字符，L25）。overlap 解决"在句号外硬切导致块边缘语义断裂"的 boundary failure。

## 白话理解
只有被强制切开的超长文本，前后两块才重叠 288 字符；短块本身完整，不重叠。这保证切点在哪断，相邻块都带上一点对方上下文。

## 真实源码调用链
```
HierarchicalChunker.chunk
  overlapChars = maxChars * forcedSplitOverlapRatio   L37  (0.12 -> 288)
  flushTextGroup: while(start<len){...; start = end - overlapChars;}  L253-269
FixedSizeChunker.chunk
  overlapChars = overlapTokens * 3 = 240              L25
```

## 唯一使用点
- `HierarchicalChunker.java:266` `start = end - overlapChars;` 仅出现在 forced split 循环。
- `FixedSizeChunker.java:51` `start = end - overlapChars;` 同样仅 forced split。

## 重叠量数学
唯一文本 100 万 token，假设全部 forced split（大文档典型）：每块与下一块重叠 12%，即每块有效新内容 88%。总索引量 ≈ 1M / 0.88 ≈ **1.136M token**，额外 ~13.6%（~136k token）为重叠重复。

## dedup / parent pooling
- [CODE FACT] `PgVectorStore.upsertChunk` L82-85 按 `content_hash`（SHA-256 前16位）去重——但相邻块内容部分重叠、整体不同，**content_hash 不同，不去重**。
- [CODE FACT] `SmallToBig.enabled=false` 默认 -> 无 parent pooling。相邻近重复 chunk 可同时进入 TopK。

## 正式机制
overlap backoff at hard split boundary；not universal overlap；no near-duplicate suppression at retrieval.

## 复杂度与规模
- 索引膨胀：~13.6%（全 forced split 假设）。
- 瓶颈：RAM/索引体积（轻微）。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| forcedSplitOverlapRatio | 0.12 | 边界更稳/索引胀 | 省索引/边界脆 | Recall/Index Size |
| overlapTokens | 80 | （仅 FixedSize 路径） | | |

## 当前实现会被什么打穿
**Failure case**：大量高度相似 sibling chunks（同节微调文本）。失败链：无 parent pooling + content_hash 不去重 -> 多个近重复 chunk 同时占 TopK -> 多样性差、真正异质结果被挤掉。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN

## 我应该怎么回答算法工程师
30秒版：overlap 默认 288 字符（12%），只在超长强制切分时相邻块重叠；短块不重叠；去重按整块 hash 所以重叠部分不去重，且默认无 parent pooling。
2分钟版：见 `HierarchicalChunker` L37/L266。overlap 解决切边界语义断裂；但相邻块因整体 hash 不同不会被 dedup，S2B 默认关，故近重复可同入 TopK。

## 记忆卡
机制：仅 forced split 重叠288字符；hash去重不覆盖重叠
瓶颈：索引微胀
旋钮：forcedSplitOverlapRatio
失败：近重复sibling占满TopK
证据：NOT PROVEN

---

# Q7 — Contextualizer 生成什么，embed 的字符串到底是什么

## 一句话答案
[CODE FACT] Contextualizer 用 LLM 为**每个 chunk** 生成 ≤1 句（≤`maxPrefixTokens×3`=240 字符）上下文前缀，存入 `Chunk.contextPrefix`（`Contextualizer` L45-90）。最终 BGE-M3 embed 的字符串 = `contextPrefix + "\n" + content`（`IngestionPipeline` L193-195）——**prefix 与 content 拼接后一起向量化**，不是只 embed content 也不是只 embed prefix。

## 白话理解
每个 chunk 把"文档标题 + 自身文本"发给 LLM，LLM 回一句"这段讲什么/在哪"。这句前缀拼在原文本前面，一起送 embedding。所以向量同时编码了局部内容和全局位置。

## 真实源码调用链
```
Contextualizer.contextualize(chunks, title)         L45
  -> contextualizeBatch: 拼 [i]+模板+chunk.content()   L65-70
  -> ChatClient.call() -> 每行一个前缀                    L74
  -> 截断 maxPrefixTokens*3=240                          L82
IngestionPipeline L166-172: chunks.set(i, new Chunk(...,prefix,...))
IngestionPipeline L193-195: texts = prefix+"\n"+content
embedder.embedBatch(texts)  -> BGE-M3                  L199
```

## 关键源码
- `Contextualizer.java:28-30` 默认 prompt：`document_title` + `chunk_text` -> "一句话描述位置/主题"。
- `IngestionPipeline.java:193-195` `texts = chunks.map(c -> (c.contextPrefix()!=null ? c.contextPrefix()+"\n" : "") + c.content())`。
- `IngestionPipeline.java:171` 前缀写回 `Chunk.contextPrefix`（不写 content）。

## prefix hallucinate 后果
[INFERENCE] 若 LLM 生成错误前缀（说这段属于别处/别主题），拼接后的向量会被拉向错误语义区域，导致该 chunk 在相关 query 下召回错乱或在错误 query 下误召回。**无检测机制**（代码无校验、无与原文一致性检查）。

## 正式机制
Anthropic-style contextual retrieval：LLM-generated context prefix prepended to chunk before embedding；dense vector encodes (prefix ⊕ content).

## 复杂度与规模
- 成本：每文档 1 次 LLM 批量调用（50 chunk/次，L57 注释）；摄入期成本。
- 瓶颈：LLM 推理（摄入期，不占查询延迟）。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| contextual.enabled | true | 召回↑ | 关->省LLM | Recall/Token Cost |
| maxPrefixTokens | 80 | 前缀长 | 短 | 语义/体积 |

## 当前实现会被什么打穿
**Failure case**：长文档中 chunk 被 LLM 误判归属（如把"附录"段说成"正文结论"）。失败链：错前缀->向量偏移->相关 query 漏召/无关 query 误召->RRF 排序错。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN（无 prefix 质量/召回增量实测于源码）

## 我应该怎么回答算法工程师
30秒版：Contextualizer 让 LLM 给每个 chunk 写一句位置前缀，最终 embed 的是"前缀+换行+原文"整体；前缀若幻觉会带偏向量，且当前无检测。
2分钟版：见 `Contextualizer.contextualize` + `IngestionPipeline` L193-195。输入是标题+chunk 文本，输出一句前缀写 `contextPrefix`，embed 时拼回。这是 Anthropic contextual retrieval 思路，但质量依赖 LLM，无校验环。

## 记忆卡
机制：LLM前缀+content拼接embed
瓶颈：摄入期LLM成本
旋钮：contextual.enabled/maxPrefixTokens
失败：前缀幻觉->向量偏移
证据：NOT PROVEN

---

# Q8 — BgeEmbedder 真实执行逻辑

## 一句话答案
[CODE FACT] `BgeEmbedder` 是延迟代理：首次 `embed/embedBatch` 才用 `RagProperties.embedding` 的 `baseUrl`（https://api.siliconflow.cn/v1）、`model`（bge-m3）、`apiKey` 构建 Spring AI `OpenAiEmbeddingModel`（`BgeEmbedder` L36-70）。dimension=1024。输入是 `prefix+"\n"+content` 字符串列表。**单条失败/整批失败**都被 `IngestionPipeline` 捕获->所有 embedding 置 null->降级 BM25-only。**batchSize=32 配置从未被读取**（死配置）。并发/timeout/retry 在 BgeEmbedder 中**均无**；normalize **代码未做**（依赖 SiliconFlow 返回，[INFERENCE] 默认归一）。2000 chunks 的请求数=Spring AI 内部 `BatchingStrategy` 决定，[UNKNOWN] 本仓不可证。

## 白话理解
BgeEmbedder 自己不直接打网络，它包了 Spring AI 的 OpenAI 兼容客户端。第一次用时才建连接。它把整批文本交给 Spring AI 的 `embed(List)`，至于 Spring AI 内部发几次 HTTP 由它的批处理策略决定——本仓代码看不到。

## 真实源码调用链
```
IngestionPipeline.embedBatch(texts)                 L199
↓
BgeEmbedder.embedBatch(texts)                        L81
  -> ensureDelegate()                                 L36  (lazy, 读 apiKey/baseUrl/model)
  -> m.embed(texts)  -> Spring AI OpenAiEmbeddingModel L84
  -> HTTP POST baseUrl+/v1/embeddings (SiliconFlow)
```
[CODE FACT] `ensureDelegate` L46-48：`key.equals(lastKey) && delegate!=null` 直接复用；L49-70 同步块内若 key 变则重建 model（lastKey 跟踪）。

## 逐项回答
- model：[CODE FACT] `properties.getEmbedding().getModel()` = "bge-m3"（RagProperties L78）。
- dimension：[CODE FACT] 1024（L79）。
- baseUrl：[CODE FACT] "https://api.siliconflow.cn/v1"（L80），L56-57 去掉尾部 `/v1`。
- delegate lazy init：[CODE FACT] L36-70，首次调用建。
- 真实 input：[CODE FACT] `texts`（prefix+content），IngestionPipeline L193-195。
- batch size：[CODE FACT] **未使用** `getBatchSize()`（RagProperties L94 定义，全仓无调用）。
- 并发方式：[CODE FACT] BgeEmbedder 本身无线程池；交给 Spring AI `embed(List)`（其内置默认批量，[UNKNOWN] 次数）。
- timeout / retry：[CODE FACT] BgeEmbedder **无**（仅 BgeReranker 有 10s/30s，L37-38）。
- normalize：[CODE FACT] 代码**未调用** normalize；[INFERENCE] SiliconFlow bge-m3 默认返回 L2 归一向量。
- 单条失败：[CODE FACT] `embed` 抛 `IllegalStateException`（无 key）或 Spring AI 异常 -> IngestionPipeline L200-205 catch -> `embeddings` 全 null，继续 upsert（BM25-only）。
- 单批失败：同上，整批 null。
- API key 变化：[CODE FACT] `lastKey` 跟踪，变化则重建 model（L46,68）。

## 2000 chunks 网络请求数
[UNKNOWN] 本仓 `BgeEmbedder.embedBatch` 直接 `m.embed(texts)`，未设置任何 batch 参数；实际请求次数由 Spring AI `OpenAiEmbeddingModel` 的 `BatchingStrategy` 默认行为决定，依赖 Spring AI 版本，源码不可证。若默认 batch 很大（如 10000）则 1 次；若小则多批。[INFERENCE] 通常 1 次。

## 正式机制
lazy-initialized embedding-model delegate；OpenAI-compatible API；no explicit batching/timeout/normalize in app code.

## 复杂度与规模
- 网络：1~N 次 HTTPS（UNKNOWN）；模型推理 O(N)。
- 瓶颈：model inference / network。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| embedding.model | bge-m3 | — | — | 质量/体积 |
| dimension | 1024 | 2048->更准 | 512->快 | Recall/RAM |
| batchSize | 32(死) | — | — | 无效 |

## 当前实现会被什么打穿
**Failure case**：SiliconFlow 限流/超时且 embedding 全失败。失败链：`embedBatch` 抛异常 -> 全 null -> 整库该文档无向量 -> 仅 BM25 召回 -> 语义 query 严重掉召回。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN

## 我应该怎么回答算法工程师
30秒版：BgeEmbedder 是 Spring AI OpenAiEmbeddingModel 的懒代理，首调建连，model=bge-m3、dim=1024、baseUrl=SiliconFlow；batchSize 配置没用，normalize 没做（靠服务端），失败整批降级 BM25。
2分钟版：见 `ensureDelegate` L36-70。输入是 prefix+content 列表，委托 `m.embed(texts)`。无 timeout/retry/并发控制，失败被 IngestionPipeline 兜底为 null 向量。2000 块的请求数取决于 Spring AI 内部批策略，本仓不可证。

## 记忆卡
机制：懒代理SpringAI，无batch/timeout/normalize
瓶颈：模型/网络
旋钮：model/dimension（batchSize死）
失败：embedding全挂->仅BM25
证据：NOT PROVEN；请求数UNKNOWN

---

# Q9 — Query embedding 到 pgvector 检索的真实 SQL

## 一句话答案
[CODE FACT] 真实 SQL（`PgVectorStore.search` L127）：
```sql
SELECT id,doc_id,content,source_uri,metadata,parent_id,children_ids,chunk_level,heading_path,page_no,
       (1-(embedding<=>?::vector)) AS s
FROM agentrt_knowledge_chunk
WHERE status='active' AND embedding IS NOT NULL
  AND (?='' OR workspace_scope=? OR workspace_scope='')
  AND (?='' OR collection=? OR collection='default')
ORDER BY embedding<=>?::vector LIMIT ?
```
`<=>` 是 pgvector **cosine distance** 算子；`ORDER BY` 升序（最近优先）；SQL 内 `s = 1 - distance` 即 **cosine similarity**；Java 直接把 `s` 存为 `ScoredRecord.score`，**没有再做 1-distance 转换**。向量候选分 = cosine similarity。

## 白话理解
query 先 embed 成向量，pgvector 用 `<=>` 算它与每个 chunk 向量的余弦距离，按距离从小到大排，取前 k。SQL 顺手把距离变成 `1-距离`（相似度）作为分数返回。

## 真实源码调用链
```
RetrievalPipeline.vectorSearch(query,limit,...)      L241
  -> embedder.embed(query)                            L244
  -> vectorStore.search(vec, limit, ...)              L245
  -> PgVectorStore.search: PreparedStatement(SQL)     L125-127
  -> rs.getDouble(11) -> ScoredRecord.score = s        L145
```

## 关键源码
- `PgVectorStore.java:127` SQL 如上；`(1-(embedding<=>?::vector)) AS s`，`ORDER BY embedding<=>?::vector LIMIT ?`。
- `PgVectorStore.java:145` `new ScoredRecord(..., rs.getDouble(11), ...)` —— score 直接取 s。

## 正式机制
cosine distance (`<=>`) with pgvector；ASC order = nearest-neighbor-first；score = 1 − distance = cosine similarity ∈ [−1,1]（归一向量）或 [0,2]（未归一）。近似性来自 HNSW（见 Q10）。

## 复杂度与规模
- 查询：HNSW 索引 O(log N) 近似（若 ef_search 足够）；全表扫描 O(N×d)。
- 瓶颈：index search / model inference（query embed）。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| LIMIT (fetchK) | 24 | 召回↑ | 延迟↓ | Recall/Latency |
| ef_search | 默认(未设) | 召回↑ | 延迟↓ | Recall/Latency |

## 当前实现会被什么打穿
**Failure case**：embedding 未归一（若 SiliconFlow 某配置返回未归一向量）。失败链：`<=>` 仍是余弦距离（pgvector 内部按是否归一处理），但 `1-distance` 范围变 [0,2]，minScore=0.5 阈值语义漂移 -> 过滤错。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN

## 我应该怎么回答算法工程师
30秒版：SQL 用 pgvector `<=>` 余弦距离，升序取前 k，分数在 SQL 里就是 `1-距离`（余弦相似度），Java 直接采用不再换算。
2分钟版：见 `PgVectorStore.search` L127。query 先 embed，SQL 用 `(1-(embedding<=>?)) AS s` 且 `ORDER BY embedding<=>? LIMIT ?`，score 即余弦相似度，无任何二次转换。scope/collection 在 WHERE 做过滤。

## 记忆卡
机制：<=>余弦距离，score=1-距离(相似度)
瓶颈：索引/query embed
旋钮：LIMIT(fetchK)、ef_search
失败：未归一->阈值漂移
证据：NOT PROVEN

---

# Q10 — HNSW 如何配置

## 一句话答案
[CODE FACT] 索引 DDL（`PgVectorStore.ensureSchema` L38）：
```sql
CREATE INDEX IF NOT EXISTS ikc_emb ON agentrt_knowledge_chunk USING hnsw (embedding vector_cosine_ops);
```
**没有 `WITH (m=..., ef_construction=...)`**，全代码**无 `SET hnsw.ef_search`**。即 m/ef_construction/ef_search 全部走 **pgvector 默认值**（m=16，ef_construction=64，ef_search 默认 40，依 pgvector 版本）。当前实现未显式调任何 HNSW 参数。

## 白话理解
建索引时只说了"用 hnsw + 余弦距离"，其余全默认。查询时也没设 ef_search。所以召回/延迟的 HNSW 旋钮在当前代码里是"隐式默认"，无法从配置调。

## 真实源码调用链
```
PgVectorStore.ensureSchema(dim)                     L32
  -> s.execute("CREATE INDEX ... USING hnsw (embedding vector_cosine_ops)")  L38
PgVectorStore.search -> 直接 SELECT ... ORDER BY embedding<=>?   L127 (无 SET)
```

## 关键源码
- `PgVectorStore.java:38` 仅 `USING hnsw (embedding vector_cosine_ops)`，无 `WITH`。
- 全仓 `rg "ef_search"` 零命中 -> 查询期未调。

## HNSW 为何快 / 近似在哪 / Recall 为何降
- 快：图分层导航，O(log N) 近邻，省去全表 O(N×d) 扫描。
- 近似：ef_search 限制每层探索的候选数；预算不够则跳过真正近邻 -> 漏召。
- Recall 降：ef_search 过低 或 m 过小（邻居少）-> 图连通性差 -> 漏近邻。
- 主旋钮：**ef_search**（查询期，Recall↔Latency 主开关）、**m**（构建期，邻居度）。当前代码两者都没设。

## 复杂度与规模
- 查询：O(log N) 近似（ef_search 足够）。
- 构建：O(N log N)，大表很慢且锁表/VACUUM 重。
- 瓶颈：index build / query latency（ef_search）。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| m | 16(默认) | 召回↑/体积↑ | 省体积 | Recall/Index Size |
| ef_construction | 64(默认) | 召回↑/构建慢 | 快 | Recall/Build |
| ef_search | 40(默认,未设) | 召回↑/延迟↑ | 延迟↓ | Recall/Latency |

## 当前实现会被什么打穿
**Failure case**：1 亿向量 + 默认 ef_search=40。失败链：ef_search 太小 -> 大库下探索候选不足 -> Recall 显著下降；同时单表 HNSW 构建/维护成本爆炸（见 Q11）。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN

## 我应该怎么回答算法工程师
30秒版：当前只建了 `hnsw(vector_cosine_ops)` 索引，m/ef_construction/ef_search 全用 pgvector 默认，代码里没设任何 HNSW 参数，也没在查询时 SET ef_search。
2分钟版：见 `PgVectorStore` L38。要调召回/延迟必须显式 `WITH (m=, ef_construction=)` 建索引并在查询前 `SET hnsw.ef_search=?`。ef_search 是查询期 Recall↔Latency 主旋钮，当前完全未碰。

## 记忆卡
机制：仅hnsw(cosine)，参数全默认
瓶颈：index build/query latency
旋钮：m/ef_construction/ef_search(均未设)
失败：大库+默认ef->Recall崩
证据：NOT PROVEN

---

# Q11 — 500K -> 100M chunks 哪里先炸

## 一句话答案
[CODE FACT] 单 PostgreSQL + 单 `agentrt_knowledge_chunk` 表 + 单 HNSW 索引"代码上支持"横向放大，但**架构上不可直接沿用 100M**。原始向量：1024-d float32 = **4096 B/条**。100M 条 = **~410 GB** 原始 + HNSW 索引开销（pgvector HNSW 约额外 1–3×，m=16 下 neighbors 存储可观）-> 总量轻易 **>1 TB**。最先炸的依次是：**(1) 单表 HNSW 构建/REINDEX/VACUUM 时间与锁**，**(2) 查询期 workspace_scope/collection 过滤无法借 HNSW 下推导致扫描退化**，**(3) RAM/磁盘**。第一个必须改变的组件 = **向量存储层**（独立向量库 Qdrant/Milvus 或 PG 按 workspace 分区 + 量化降维）。

## 白话理解
100M 条 1024 维向量直接塞一张 PG 表，光原始数据就 400GB+，HNSW 图再翻倍。建索引要很久且占满资源；查询时还要按 `workspace_scope` 过滤，而 HNSW 索引不按 scope 分区，大库下过滤退化。单 PG 扛不住。

## 真实源码调用链（规模相关）
```
PgVectorStore.ensureSchema: 单表 agentrt_knowledge_chunk + 单 hnsw 索引  L37-38
PgVectorStore.search: WHERE workspace_scope/collection + ORDER BY embedding<=>  L127
  -> 过滤在向量扫描后/中做, 无 scope 分区索引
```

## 量级估算
- 1024×4B = 4096 B/vec。
- 500K：~2 GB 原始，可行。
- 100M：~410 GB 原始；HNSW(m=16) 额外 neighbors ≈ 每 vec 数十 B~数百 B -> 总量 >1 TB。
- 索引构建：100M 条 HNSW 构建耗时小时~天级，且 VACUUM/ANALYZE 维护重。

## "代码支持" vs "架构可扩展"
- 代码支持：同一 `upsert`/`search` SQL 对任意 N 工作（逻辑成立）。
- 架构可扩展：[INFERENCE] 单 PG 实例在 100M 下受限于单表大小、单机 RAM/磁盘、索引维护、scope 过滤下推。需分片/分区、独立向量库、量化（PQ/binary）、降维。

## 第一个必改组件
向量存储层（Store provider）。`RagProperties.Store.provider="pgvector"`（L100）应演进为分片 PG 或 Qdrant/Milvus；scope 维度需做物理分区而非 WHERE 过滤。

## 复杂度与规模
- 适用：500K OK；10M 吃力；100M 不可行单实例；1 亿+ 必须分布式。
- 瓶颈：disk / index build / query filtering。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| dimension | 1024 | 更准/体积↑ | 512->体积½ | Index Size/Recall |
| (无) 量化 | 无 | — | — | 体积 |
| scope 分区 | 无 | — | — | Query Latency |

## 当前实现会被什么打穿
**Failure case**：100M 向量单 PG。失败链：HNSW 构建超时/磁盘满 -> REINDEX 失败 -> 查询退全表扫描 -> P95 爆。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN（无 100M 压测）

## 我应该怎么回答算法工程师
30秒版：100M×1024-float 原始就 410GB，加 HNSW 超 1TB；单 PG 单表单索引在构建/维护/scope 过滤下推上都扛不住，第一个要换的是向量存储层（分区或独立向量库+量化）。
2分钟版：见量级估算。代码逻辑可放大但架构不行；`workspace_scope` 过滤靠 WHERE 不靠索引分区，大库退化。Store.provider 应从 pgvector 演进为分片/独立向量库。

## 记忆卡
机制：单表单hnsw，参数默认
瓶颈：disk/index build/scope过滤
旋钮：dimension/量化/分区(均无)
失败：100M->构建/磁盘/扫描炸
证据：NOT PROVEN

---

# Q12 — PgLexicalRetriever 是不是真 BM25

## 一句话答案
DOCUMENTATION MISMATCH：配置与代码把词法路叫 "BM25"（`bm25Weight`、`RetrieveMode.BM25_ONLY`），但 [CODE FACT] 真实 SQL（`JDBCMappers.searchByTokens` L168-177）用的是 **PostgreSQL Full Text Search `ts_rank` + `websearch_to_tsquery('simple', ...)`**：
```sql
SELECT ...,
  ts_rank(to_tsvector('simple', coalesce(tokens, content)),
          websearch_to_tsquery('simple', ?)) AS score
FROM agentrt_knowledge_chunk
WHERE ... AND to_tsvector('simple', coalesce(tokens, content)) @@ websearch_to_tsquery('simple', ?)
ORDER BY score DESC LIMIT ?
```
这是 **PG FTS**，不是 BM25。**没有 k1、没有 b、没有 BM25 IDF 公式**。jieba tokens 在摄入时写入 `tokens` 列（`IngestionPipeline.tokenizeChinese` -> `PgVectorStore` 字段），query 在检索时由 `PgLexicalRetriever.tokenize`（jieba）切词后空格拼接成 tsquery。

## 白话理解
文档入库时把正文用 jieba 切成词存进 `tokens` 列；query 进来也用 jieba 切词，拼成 PG 的 `websearch_to_tsquery`。PG 用 `simple` 词典把词转 lexeme 做匹配，`ts_rank` 按词频+位置权重打分。这是经典 PG 全文检索，不是 Okapi BM25。

## 真实源码调用链
```
PgLexicalRetriever.search(query,...)                L22
  -> tokenize(query)  jieba.sentenceProcess          L24,L61
  -> jdbc.searchByTokens(tsquery, topK, ...)         L34
  -> JDBCMappers.searchByTokens: ts_rank + websearch_to_tsquery  L168-177
摄入侧:
IngestionPipeline.tokenizeChinese(content)          L260,554-559 -> segmenter.sentenceProcess 拼空格
  -> VectorRecord.tokens 列                           L260
```

## 关键源码
- `JDBCMappers.java:171` `ts_rank(to_tsvector('simple', coalesce(tokens, content)), websearch_to_tsquery('simple', ?)) AS score`。
- `PgLexicalRetriever.java:61` `segmenter.sentenceProcess(text)` 切词。
- `IngestionPipeline.java:554-559` `tokenizeChinese`：jieba 切词空格连接写入 `tokens`。

## BM25 核查
- k1：无（代码/SQL 无 k1）。
- b：无。
- 公式：PG `ts_rank` 用位置权重（D/C/B/A 系数）的 TF 加权，**不是** BM25 的 `(k1+1)·tf / (k1·(1-b+b·dl/avgdl)+tf)`。
- 结论：[CODE FACT] 这是 PG FTS，不是 BM25。

## jieba 写入/查询
- 写入：`IngestionPipeline.tokenizeChinese` -> `PgVectorStore` 把 `tokens` 列落库（L260）。
- 查询：`PgLexicalRetriever.tokenize` 过滤单字/标点、转义，空格拼接为 tsquery（L59-69）。

## 正式机制
PostgreSQL text search（`ts_rank` + `websearch_to_tsquery`，`simple` dict）；jieba pre-tokenization stored in `tokens` column；lexical matching, not probabilistic BM25.

## 复杂度与规模
- 查询：FTS 索引（若有）-> O(log) ；当前代码**未建 tsvector GIN 索引**（[CODE FACT] ensureSchema 只建 hnsw 索引，L38，无 GIN）。
- 瓶颈：无 GIN 时全表 `to_tsvector` 计算 -> 大库慢。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| (无) GIN 索引 | 无 | 加->快 | — | Latency |
| tokens 列 | jieba | — | — | Recall |

## 当前实现会被什么打穿
**Failure case**：100M chunks 无 GIN 索引做词法检索。失败链：每查询对全表 `to_tsvector(coalesce(tokens,content))` -> 全表扫描 -> 延迟爆。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN

## 我应该怎么回答算法工程师
30秒版：不是真 BM25，是 PostgreSQL FTS 的 `ts_rank`+`websearch_to_tsquery`，无 k1/b；jieba 词存 `tokens` 列，query 也 jieba 切词。而且当前没建 GIN 索引，大表会全扫。
2分钟版：见 `JDBCMappers.searchByTokens` L171。命名"BM25"是误称。要真 BM25 需自实现或换引擎；当前架构是 PG 全文检索。注意 ensureSchema 未建 tsvector GIN 索引，规模上来必慢。

## 记忆卡
机制：PG FTS ts_rank，非BM25；无GIN索引
瓶颈：无GIN->全表to_tsvector
旋钮：加GIN索引(未做)
失败：大库词法全扫
证据：NOT PROVEN

---

# Q13 — Dense / Lexical 各取多少 candidates，RRF 手算

## 一句话答案
[CODE FACT] 两路候选数 = `fetchK = topK * 3`（RetrievalPipeline L109）。默认 `topK=8` -> **每路 24 条**（`LIMIT 24`）。Dense 经 `PgVectorStore.search` 的 `LIMIT ?`（L127 末参），Lexical 经 `JDBCMappers.searchByTokens` 的 `LIMIT ?`（L177 末参）。你给的"各取 50"是假设值，下方按假设手算。candidate depth ↑ -> Recall↑、Latency↑、Reranker Cost↑。

## 白话理解
默认不是 50，是 24。两路各取 24 个候选进 RRF 融合。若按你的假设各取 50，则融合池更大。

## 真实源码调用链
```
RetrievalPipeline.executeInternal                    L78
  fetchK = topK * 3 = 24                              L109
  vectorSearch(q, fetchK, ...) -> vectorStore.search(vec, limit=24)  L115,L245
  lexicalRetriever.search(q, [], fetchK, ...) -> searchByTokens(..., limit=24)  L117,L34
  rrfFuse(vectorResults, lexicalResults)              L150
```

## 假设手算（Dense rank 80 + Lexical rank 3，各取 50）
RRF 公式 `score = Σ w/(k+rank)`（k=60，w=1.0）。
- Dense rank 80：1/(60+80) = 1/140 ≈ 0.007143
- Lexical rank 3：1/(60+3) = 1/63 ≈ 0.015873
- 融合（同 chunk 两路命中累加）：0.007143 + 0.015873 = **0.023016**

若只在 Dense rank 80（Lexical 未命中）：0.007143。可见 Lexical rank 3 贡献更大（因 rank 小）。

## candidate depth 影响
| depth | Recall | Latency | Reranker Cost |
|---|---|---|---|
| ↑ | ↑（更多 gold 入池） | ↑（ANN/FTS 扫更大） | ↑（若 rerank 则更多文档×cross-encoder） |
| ↓ | ↓ | ↓ | ↓ |

## 正式机制
fixed candidate depth `topK*3` per lane；reciprocal rank fusion over two lane result lists.

## 复杂度与规模
- 查询：两路并行（`RETRIEVAL_EXECUTOR` 4 线程，L30），各 LIMIT 24。
- 瓶颈：query latency（depth↑ 线性涨）。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| fetchK (=topK*3) | 24 | 召回↑/延迟↑ | 延迟↓ | Recall/Latency |
| topK | 8 | 最终多 | 少 | 输出量 |

## 当前实现会被什么打穿
**Failure case**：Gold chunk 在 Dense rank 80、Lexical rank 3（都靠后/边缘）。失败链：融合分 0.023 仍可能低于其他高分项 -> 若最终 topK 小则被截掉。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN

## 我应该怎么回答算法工程师
30秒版：两路各取 `topK*3=24`（默认），不是 50；Dense 走 pgvector LIMIT，Lexical 走 FTS LIMIT。按你假设 50：Dense80+Lexical3 融合分 0.023，Lexical 贡献更大。candidate depth 越大召回越高但延迟和 rerank 成本也涨。
2分钟版：见 `fetchK=topK*3` L109 与两路 SQL 的 LIMIT。RRF 累加两路 rank 倒数。depth 是 Recall↔Latency 的直接旋钮。

## 记忆卡
机制：每路fetchK=topK*3=24；RRF累加
瓶颈：query latency
旋钮：fetchK/topK
失败：gold边缘rank->被topK截
证据：NOT PROVEN

---

# Q14 — 当前 RRF 真实实现

## 一句话答案
[CODE FACT] `RetrievalPipeline.rrfFuse`（`static` L256-276）：`k=60.0` 硬编码；权重 `new double[]{1.0,1.0}` 硬编码（L253 两参版本调用）；`score += w/(k + i + 1)`（i=0-based rank）；同 id 跨路命中用 `Map<String,Double>` 按 `r.id()` 累加（L266-267）；`combined.putIfAbsent` 保留首条记录。DOCUMENTATION MISMATCH：`RagProperties.vectorWeight=0.7 / bm25Weight=0.3` 与 `mergeMode=rrf` 在此**未被使用**。k=60 是 Cormack 经典值，[NOT PROVEN] 代码内无任何实验依据。

## 白话理解
RRF 把两路结果按排名倒数加权求和，k=60 防止第一名权重过大。同一 chunk 两路都中出现就加分。代码里两路权重都是 1，配置里的 0.7/0.3 没接进来。

## 真实源码调用链
```
RetrievalPipeline.rrfFuse(vector, lexical)          L252
  -> rrfFuse(List.of(vector,lexical), new double[]{1.0,1.0})  L253
  -> for lane: for i: scores.merge(id, w/(k+i+1), sum)       L264-267
  -> 按 score 降序返回                                    L270-275
```

## 关键源码
- `RetrievalPipeline.java:259` `double k = 60.0;`
- `L263` `double w = (weights!=null && li<weights.length) ? weights[li] : 1.0;`
- `L266` `scores.merge(r.id(), w / (k + i + 1), Double::sum);`
- `L267` `combined.putIfAbsent(r.id(), r);`（去重保留首记录）

## 手算
- Dense rank 2 + Lexical rank 20：
  - 2/(60+2)=1/62≈0.016129；20/(60+20)=1/80=0.012500；合计 **0.028629**
- Dense rank 5 only：1/(60+5)=1/65≈**0.015385**
- 结论：**Dense rank2 + Lexical rank20（0.0286）> Dense rank5 only（0.0154）**。

## 正式机制
Reciprocal Rank Fusion（Cormack et al. 2009）：`RRF(d)=Σ_q w_q/(k+rank_q(d))`；rank-normalized；no score normalization needed；k dampens top-rank dominance.

## 复杂度与规模
- 查询：O(candidates)，可忽略。
- 瓶颈：无。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| k | 60 | 压低头部权重 | 头部更主导 | 融合平滑度 |
| 权重(配置) | 0.7/0.3(死) | — | — | 无效 |

## 当前实现会被什么打穿
**Failure case**：Dense 高质量但 rank 靠后（rank 30），Lexical 噪声 rank 1。失败链：Lexical rank1 贡献 1/61≈0.016，可能盖过 Dense 真正相关项 -> 噪声 lexical 项进 TopK。

## 当前有没有证据证明
- k=60 实验依据：NOT PROVEN（代码无）
- 权重 0.7/0.3 生效：NOT PROVEN（代码未接）

## 我应该怎么回答算法工程师
30秒版：RRF 是 `Σ 1/(60+rank)`，两路权重硬编码 1.0，k=60；同 chunk 两路命中累加；配置里的 0.7/0.3 权重根本没接进融合。k=60 无本仓实验依据。
2分钟版：见 `rrfFuse` L256-276。同 id 用 Map 累加，k 固定 60。手算：Dense2+Lexical20=0.0286 > Dense5only=0.0154。注意 vectorWeight/bm25Weight 是死配置。

## 记忆卡
机制：RRF Σ1/(60+rank)，权重硬编码1.0
瓶颈：无
旋钮：k(权重配置死)
失败：lexical噪声rank1盖过dense
证据：k依据NOT PROVEN；权重未接

---

# Q15 — Reranker 处理多少 candidate，输入格式，输出如何

## 一句话答案
[CODE FACT] reranker 处理 **RRF 融合后的全部候选（fetchK=24 条）**；`RetrievalPipeline` 调 `reranker.rerank(query, candidates, topK)`（L169），`topN` 参数传入 = `topK`（=8）。`BgeReranker` 实际 `top_n = topN>0?topN:5` -> **8**（L66）。输入 = query + 每个 candidate 的 `content` 截断到 **1500 字符**（L52-55），**不含 contextPrefix**、**不对 parent 扩展后内容 rerank**（S2B 默认关）。输出 `relevance_score` 替换 `ScoredRecord.score`（L81-86）。**无 threshold**；最终仍按 `minScore`（默认 0.5）过滤（HYBRID_RERANK 下 `rrfUsed=false` -> 应用该阈值，L181）。保留 `topK=8`。默认 `rerank.enabled=false` -> `NoopReranker` 不改序。

## 白话理解
融合出 24 条，全送 cross-encoder 重排，返回按相关性打分的前 8 条。每条文本截 1500 字符。没有相关性阈值，但最后还会被 minScore=0.5 卡一道。默认根本不启用 rerank。

## 真实源码调用链
```
RetrievalPipeline.executeInternal
  if mode==HYBRID_RERANK: candidates = reranker.rerank(q, candidates, topK)  L167-169
    -> BgeReranker.rerank(query, candidates, topN=8)                          L43
      -> documents = content.truncate(1500)                                  L52-55
      -> POST baseUrl+/v1/rerank {model, query, documents, top_n:8}           L62-72
      -> results: index + relevance_score -> 替换 score                       L79-87
  -> 最终 filter: rrfUsed? 全留 : score>=minScore(0.5)                        L178-184
```

## 关键源码
- `BgeReranker.java:54` `c.length() > 1500 ? c.substring(0, 1500) : c`
- `BgeReranker.java:66` `body.put("top_n", topN > 0 ? topN : properties.getRerank().getTopN());` -> topN=8。
- `BgeReranker.java:81` `double score = r.get("relevance_score")` 替换。
- `RetrievalPipeline.java:181` `return rrfUsed || r.score() >= scoreThreshold;` -> HYBRID_RERANK 下 rrfUsed=false -> 应用 0.5 阈值。

## 为何不能处理整个 corpus
cross-encoder 对 (query, doc) 成对编码，O(N×seq_len) 计算贵；必须先 ANN+FTS 缩小到几十~几百条再 rerank。

## candidate depth 20->200 影响
- Recall：↑（更多 gold 入池被精排）。
- P95：↑（200 条 × cross-encoder 推理，网络+模型）。
- API cost：↑（线性于文档数）。

## 正式机制
cross-encoder reranking（BAAI/bge-reranker-v2-m3 via SiliconFlow）；candidate-set reranking after fusion；not corpus-wide.

## 复杂度与规模
- 成本：每次查询 1 次 rerank API（24 文档），~网络 30s 超时（L38）。
- 瓶颈：model inference / network（查询期）。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| rerank.enabled | false | 开->准 | 关->快 | Recall/Latency/API |
| rerank.topN | 5(实际传8) | 多 | 少 | 输出 |
| fetchK | 24 | 池大->准 | 延迟↓ | Recall/Latency |

## 当前实现会被什么打穿
**Failure case**：开启 rerank 且 query 含医疗实体（触发 HYBRID_RERANK）-> 每次查询多一次 SiliconFlow rerank 网络调用（超时 30s）。失败链：P95 远超 100ms；或 reranker 不可用 -> 降级原序（L93-100）。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN

## 我应该怎么回答算法工程师
30秒版：rerank 吃 RRF 后 24 条候选，content 截 1500 字符（不含 prefix、不含 parent 扩展），调 SiliconFlow 返回前 8 按 relevance_score 替换分；无阈值但最后过 minScore=0.5；默认关闭。不能扫全库因为 cross-encoder 太贵。
2分钟版：见 `BgeReranker.rerank` L43-101 + `RetrievalPipeline` L167-169。candidate depth 从 20 提到 200：召回升、P95 升、API 成本升。depth 是 rerank 期 Recall↔Cost 主旋钮。

## 记忆卡
机制：RRF后24条cross-encoder，截1500char，top8
瓶颈：查询期网络/模型
旋钮：rerank.enabled/topN/fetchK
失败：开rerank->P95爆/降级
证据：NOT PROVEN

---

# Q16 — Small-to-Big / parent merge 真实机制

## 一句话答案
[CODE FACT] `RetrievalPipeline.expandToAdjacentChunks`：若 `smallToBig.enabled`（**默认 false**）-> `mergeByParent`，否则若 `adjacentCount>0` 取相邻块拼接（L287-318）。**默认 S2B 整体关闭**。mergeByParent（L320-392）：按 `parentChunkId` 分组；同组 **≥2 个 sibling** 才考虑；`coverage = siblings.size() / allChildren.size()`；**coverage ≥ 0.3** 才用 parent 内容替换这组 child（L369-370）。parent 经 `getChunkById(parentId)` 取（L356）。**30% 阈值无 benchmark 证明**。存在结构性偏差：子块少的 parent 更容易过 30%。

## 白话理解
命中几个子块后，看它们占该父块全部子块的比例。≥30% 就把这几个子块换成父块整段（更大上下文）。父块只有 3 个子块、命中 1 个（33%）就换；父块 100 个子块、命中 29 个（29%）反而不换——这显然对小父块有利。

## 真实源码调用链
```
RetrievalPipeline.expandToAdjacentChunks          L287
  if smallToBig.enabled -> mergeByParent           L289-291
    group by parentChunkId                         L330-338
    if siblings>=2:                                L351
      parent = getChunkById(parentId)              L356
      coverage = siblings/allChildren              L369
      if coverage>=0.3 -> 替换 child 为 parent       L370-378
```

## 关键源码
- `RetrievalPipeline.java:369` `double coverage = (double) siblings.size() / allChildren.size();`
- `L370` `if (coverage >= 0.3)` -> 用 parent.content 替换。
- `L351` `if (siblings.size() < 2)` -> 不合并（单命中不换）。

## 两个实例
- Parent A 3 子块，命中 1：coverage=1/3≈0.33 ≥0.3 -> **替换为 parent**。
- Parent B 100 子块，命中 29：coverage=29/100=0.29 <0.3 -> **不替换**，保留 29 个子块。

## structural bias
[INFERENCE] 阈值绝对比例对小父块（少子块）宽松、大父块（多子块）严苛。命中数相同下，小父块更易触发 parent 替换 -> 小聚类文档倾向返回大块，大聚类文档倾向返回碎片，召回一致性受块数结构影响。

## 30% 是否最优
[NOT PROVEN] 源码无任何 ablation/benchmark 支撑 0.3。

## 正式机制
small-to-big via parent expansion with coverage-gated replacement；threshold-based merge；not learned.

## 复杂度与规模
- 查询：每命中组 1 次 `getChunkById` DB 查询 -> DB round trip，增加延迟。
- 瓶颈：query latency（DB 往返）/ DB。

## Trade-off 控制旋钮
| 参数 | 当前值 | 调大 | 调小 | 影响 |
|---|---|---|---|---|
| smallToBig.enabled | false | 上下文↑/延迟↑ | 关 | Recall/Latency |
| adjacentCount | 2 | 上下文↑ | 少 | Recall |
| coverage 阈值 | 0.3(硬编码) | 易换父 | 难换 | Recall |

## 当前实现会被什么打穿
**Failure case**：大父块（100 子块）命中 29（29%）。失败链：差 1% 不过阈值 -> 返回 29 碎片而非父块 -> 下游 LLM 只见碎片失全局。

## 当前有没有证据证明
- Test / Benchmark / Metric / Production：NOT PROVEN（0.3 无依据）

## 我应该怎么回答算法工程师
30秒版：S2B 默认关。开启后按 parentChunkId 分组，同组≥2 且命中率≥30% 才用父块替换子块；父块 3 子命中1（33%）换，100 子命中29（29%）不换——小父块占便宜，30% 无 benchmark 依据。
2分钟版：见 `mergeByParent` L320-392。coverage=siblings/allChildren，阈值硬编码 0.3。绝对比例导致块数结构偏差。每次合并多一次 DB 查 parent。

## 记忆卡
机制：按parent分组，≥2且coverage≥0.3换父
瓶颈：查询期DB往返
旋钮：enabled/adjacentCount/0.3(硬编码)
失败：大父块差1%不过阈->碎片
证据：0.3 NOT PROVEN

---

# Q17 — 从 benchmark/test 选一个真实失败 Query 反向追踪

## 一句话答案
[NOT AVAILABLE] 本仓存在评测框架（`RagEvalBaselineTest`、`RetrievalGoldenFixture`、`eval/` 下 GoldenCase/Qrel），但**源码中未记录任何带逐阶段归因（PARSE->…->TOPK）的失败 query 实例**。无法从源码定位"gold evidence 第一次消失在哪一步"，故不虚构。

## 白话理解
代码里有 golden query + expectedFragments 的测试结构，也有解析质量 benchmark，但没有把某个具体 query 的失败归因到 PARSE/CHUNK/INDEX/DENSE/LEXICAL/FUSION/RERANK/S2B/TOPK 某一环的现成记录。按你的要求，没有就写 NOT AVAILABLE。

## 真实源码调用链（框架存在性）
```
RagEvalBaselineTest                                   (src/test)
  GoldenQuery(query, expectedFragments)               L39
  匹配率 = expectedFragments 在 allText 中占比          L191-192
eval/RetrievalGoldenFixture / GoldenCase / Qrel        (结构存在)
```
[CODE FACT] 这些是**测试/评估脚手架**，不含"已判定失败 + 阶段归因"的数据。

## Failure Attribution
- PARSE / QUALITY_GATE / CHUNK / INDEX / DENSE / LEXICAL / FUSION / RERANK / S2B / TOPK：**NOT AVAILABLE**（无源码内失败实例）。

## 当前有没有证据证明
- Test: 有框架（RagEvalBaselineTest）
- Benchmark: 有解析 benchmark（OmniDocBenchParserBenchmarkTest）
- Metric: 框架计算片段匹配率，但无失败阶段归因记录
- Production evidence: NOT PROVEN

## 我应该怎么回答算法工程师
30秒版：评测框架在，但没有带阶段归因的失败 query 实例落库，所以无法指认"gold 第一次消失在哪步"——按规约标 NOT AVAILABLE，不编。
2分钟版：要回答这题，需要跑 `RagEvalBaselineTest` 或 `ParseGoldenBenchmark` 拿到具体失败 query，再用 `RetrievalPipeline.executeDebug` 的 `StageCollector` 逐阶段追踪。当前源码只提供能力，不提供结论数据。

## 记忆卡
机制：评测框架在，失败归因数据无
瓶颈：缺失败实例数据
旋钮：需跑debug模式采集
失败：NOT AVAILABLE（不虚构）
证据：框架有/归因无

---

# Q18 — 生产硬约束（P95<100ms / 8GB RAM / 固定 embedding+LLM budget）配置建议

## 一句话答案
基于真实源码的硬约束配置建议（每项标依据）：
- **QueryTransformer：OFF**（默认已 off，`enabled=false`）—— [CODE-SUPPORTED] 省 LLM 调用，零查询成本。
- **Contextualizer：保留（ingestion-only）** —— [CODE-SUPPORTED] 只在摄入期跑 LLM，不占查询延迟；在固定 LLM budget 内提升召回。
- **candidateTopK (fetchK)：= topK*3**（默认 24）—— [CODE-SUPPORTED]；若 P95 吃紧可降到 topK*2（[INFERENCE] 降延迟换召回）。
- **RRF：k=60 保留** —— [CODE-SUPPORTED]。
- **rerankDepth：保持关闭**（默认 `rerank.enabled=false`）—— [CODE-SUPPORTED]；一旦开启每次查询多一次 SiliconFlow 网络调用（超时 30s），直接击穿 P95<100ms。注意 QueryPlanner 遇医疗实体会强制 HYBRID_RERANK，但 NoopReranker 不改序、无网络 -> [CODE-SUPPORTED] 安全。
- **S2B：保持关闭**（默认 false）—— [CODE-SUPPORTED]；开启会为每个命中组加 `getChunkById` DB 往返，涨延迟。
- **HNSW ef_search：未配置**；建议显式设低值（如 20–40）以保 P95 —— [INFERENCE]（代码无 SET，需新增 `SET hnsw.ef_search`）。
- **minScore：保留 0.5** —— [CODE-SUPPORTED] 过滤低分。
- **embedding budget：固定不变** —— BgeEmbedder 懒代理，批量调用，无额外旋钮——[CODE-SUPPORTED]。

## 白话理解
查询路径要快：关掉所有查询期 LLM/DB 往返（QueryTransformer、Reranker、S2B 全关），只留 pgvector ANN + PG FTS 两路并行（4 线程池）+ RRF。Contextualizer 的钱花在摄入期，不碰查询延迟。HNSW 的 ef_search 当前没设，要补一个低值保延迟。

## 配置表
| 项 | 建议 | 依据 | 影响 |
|---|---|---|---|
| QueryTransformer | OFF | CODE-SUPPORTED | 省LLM/延迟 |
| Contextualizer | 保留(摄入期) | CODE-SUPPORTED | Recall↑/摄入LLM成本 |
| fetchK | topK*3 (或*2) | CODE-SUPPORTED/INFERENCE | Recall↔Latency |
| RRF k | 60 | CODE-SUPPORTED | 融合 |
| Reranker | OFF | CODE-SUPPORTED | 保P95 |
| S2B | OFF | CODE-SUPPORTED | 保P95 |
| ef_search | 低(20-40) | INFERENCE | Recall↔Latency |
| minScore | 0.5 | CODE-SUPPORTED | 过滤 |

## 正式机制
latency-budgeted hybrid retrieval：two parallel lanes（ANN + FTS）+ RRF；defer all LLM/DB enrichment to ingest or disable at query.

## 复杂度与规模
- 查询延迟主项：query embed（1 次网络）+ 两路并行检索（4 线程）+ RRF（O(24)）。无 rerank/S2B/transform -> 可压 <100ms（[INFERENCE]，需实测）。
- 瓶颈：query embed 网络、PG 检索。

## Trade-off 控制旋钮
| 参数 | 当前值 | 建议 | 影响 |
|---|---|---|---|
| rerank.enabled | false | 保持 | P95 |
| smallToBig.enabled | false | 保持 | P95 |
| queryTransform.enabled | false | 保持 | P95 |
| fetchK | 24 | 可↓ | Latency/Recall |
| ef_search | 默认 | 设低 | Latency/Recall |

## 当前实现会被什么打穿
**Failure case**：query 含医疗实体 -> QueryPlanner 强制 HYBRID_RERANK；若误把 `rerank.enabled=true` -> 每次查询多 SiliconFlow 调用（30s 超时）-> P95 爆。所以必须保持 rerank.enabled=false（[CODE-SUPPORTED] 由 NoopReranker 兜底）。

## 当前有没有证据证明
- 以上"P95<100ms 可达"：[INFERENCE]（无本仓延迟压测）。
- 各开关默认值：[CODE-SUPPORTED]（RagProperties/RagAutoConfiguration）。
- Benchmark：NOT PROVEN（无 P95 实测）。

## 我应该怎么回答算法工程师
30秒版：查询路径全关 LLM/DB 往返（QueryTransformer、Reranker、S2B 都 OFF），只留 pgvector+FTS 并行 + RRF；Contextualizer 钱花在摄入期；ef_search 当前没设要补低值保延迟。这样最稳过 P95<100ms。
2分钟版：见配置表。默认开关已满足大部分（transform/rerank/s2b 全 off）。关键风险是 QueryPlanner 遇医疗实体强制 HYBRID_RERANK——靠 NoopReranker 兜底不联网才安全，所以 rerank.enabled 必须保持 false。ef_search 是唯一需新增的查询期旋钮（当前代码完全没设）。

## 记忆卡
机制：查询期只留ANN+FTS+RRF，其余关
瓶颈：query embed/PG
旋钮：transform/rerank/s2b关；ef_search待补
失败：开rerank->P95爆
证据：默认值CODE-SUPPORTED；P95 INFERENCE
