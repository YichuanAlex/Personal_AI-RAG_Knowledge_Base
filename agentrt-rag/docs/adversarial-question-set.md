# Adversarial Question Set — AgentRT RAG Demo Readiness

## Coverage Check

| Critical Path | Questions |
|---------------|-----------|
| Dense Lane | Q1, Q4 |
| Lexical Lane | Q2, Q5 |
| RRF Fusion | Q3 |
| Reranker | Q6, Q7 |
| Small-to-Big | Q8, Q9 |
| Embedding | Q4 |
| Ingestion | Q10 |
| Config Reality | Q3, Q4, Q6, Q11 |
| Error/Degradation | Q7, Q12 |
| Observability | Q11 |

---

## Q1
**问题**: Dense 检索的 `<=>` operator 返回的是 cosine distance (0=identical, 2=opposite) 还是 cosine similarity (-1 to 1)? Java 代码是否做了 1-distance → similarity 转换? 

**Why matters**: 如果 score 语义错误，RRF 输入和 threshold 过滤全部错误。
**Risk**: DENSE lane score interpretation
**Required evidence**: JDBCMappers SQL + vectorSearch 返回值处理

---

## Q2
**问题**: 当前 lexical search 的 `ts_rank` 使用的是 `ts_rank` 还是 `ts_rank_cd`? OR-separated to_tsquery 的 token 拼接是否有 sanitization (防止 `|` 在原始 token 中出现导致语法错误)?

**Why matters**: PostgreSQL `ts_rank` normalizes by document length → 短文档偏高分。OR query 无 sanitize → SQL injection-like failure。
**Risk**: LEXICAL lane score interpretation + SQL safety
**Required evidence**: PgLexicalRetriever.search() + JDBCMappers

---

## Q3
**问题**: `RagProperties.search.rrf.denseWeight=0.7` 和 `lexicalWeight=0.3` 在 RRF 路径中 **现在是否真正进入 rrfFuse() 的 weights 数组**？请 trace 从 @ConfigurationProperties binding 到 rrfFuse(List, double[], k, contribOut) 的完整传递链。

**Why matters**: 之前的 18QA 审计发现这是 DOCUMENTATION MISMATCH (硬编码 [1.0,1.0])。需要验证修复是否真的生效。
**Risk**: RRF fusion weight dead config regression
**Required evidence**: RagProperties.Search.Rrf 字段 → RetrievalPipeline.rrfFuse instance method → static rrfFuse

---

## Q4
**问题**: `application-dev.properties` 中 `agentrt.rag.embedding.batchSize` 的值是多少？`BgeEmbedder` 中哪个方法读取这个值？如果未读取，每次 embed 调用实际发送多少个 text 到 SiliconFlow API？

**Why matters**: 18QA 标记为 DEAD CONFIG。如果仍未修复，128 个 query 并发时每个都单独发 API 请求，而非 batch。
**Risk**: Embedding API cost + latency
**Required evidence**: BgeEmbedder.embed() 源码

---

## Q5
**问题**: 当前 PgLexicalRetriever 执行 `to_tsquery('simple', ...)` 的真实 SQL 是否有参数绑定限制？如果 query 中包含特殊字符 (例如 `:` 或 `&`)，PG 的 `to_tsquery` 是否会抛异常？异常是否被 catch 并返回空结果，还是抛到调用链？

**Why matters**: 生产 query 可能含特殊字符，导致整个 retrieval 失败而非优雅降级。
**Risk**: ERROR PATH GAP
**Required evidence**: PgLexicalRetriever.search() exception handling

---

## Q6
**问题**: 当前 Reranker 在 `application-dev.properties` 中 `rerank.enabled=true`。但 RagAutoConfiguration 中 reranker Bean 的 condition 是 **仅检查 `p.getRerank().isEnabled()` 吗？还是也检查 apiKey 非空？** 如果 apiKey 过期/无效，运行时是 SILENT FALLBACK 到 Noop 还是抛异常？

**Why matters**: enabled=true 但 apiKey 无效 → 运行时 RERANK_DEGRADED。需要确认 degradation 路径是否被 trace 捕获。
**Risk**: SILENT FALLBACK
**Required evidence**: RagAutoConfiguration.reranker() + BgeReranker.rerank() exception handling

---

## Q7
**问题**: 若 Reranker API 调用超时 (timeout=60s, line 31-35)，`RetrievalPipeline` line 215 的 catch 块捕获的是哪个异常类型？捕获后 `rerankStatus=RERANK_DEGRADED`，但 **原始 RRF 排序的 candidates 是否保持不动？** 还是 rerank 已经 mutate 了 in-place？

**Why matters**: 部分 rerank 成功 + 部分超时 → 可能返回一个混合排序状态 (部分 reranked + 部分 original)。
**Risk**: State corruption on partial failure
**Required evidence**: BgeReranker.rerank() timeout + RetreatPipeline exception handling

---

## Q8
**问题**: `mergeByParent()` line 453 调用 `vectorStore.getChunkById(parentId)`。如果 parent 行的 `children_ids` 字段为 `null` 或 `"[]"`, line 461 会返回空列表 → coverage=0 → parent 永远不会被用来替换 children。**当前 PG 中实际存储的 chunk 数据，有多少行有非空 `children_ids`？**

**Why matters**: 如果 parent rows 不存在或 `children_ids` 为空，S2B 机制恒 NOT_TRIGGERED。
**Risk**: EXECUTED BUT INEFFECTIVE
**Required evidence**: DemoPreflight.s2bPreflight() PG probe + actual DB state

---

## Q9
**问题**: `expandToAdjacentChunks()` line 392-397 依赖 chunk id 格式 `{docId}#{seq}`。如果 id 格式不匹配 (例如 ingestion 时生成的 id 是 UUID 而非 `{docId}#{seq}`)，**parseInt 失败后是静默 skip，还是抛异常？** skip 后 S2B status 仍然报 ACTIVE？

**Why matters**: chunk id 格式影响 S2B 的 adjacent expansion 路径是否真正工作。
**Risk**: EXECUTED BUT INEFFECTIVE (adjacent path)
**Required evidence**: IngestionPipeline chunk id generation + expandToAdjacentChunks logic

---

## Q10
**问题**: `IngestionPipeline.execute()` 中 `upsert(records)` 调用发生在 embed 全部完成之后。**是否在一个事务中？** 如果是，embedding API 失败后，已完成的 embedding 是否全部丢失？如果是多事务，部分 chunk 写入后 embed 失败 → 脏数据残留？

**Why matters**: 事务边界决定失败恢复行为。
**Risk**: Data loss / partial write
**Required evidence**: PgVectorStore.upsert() transaction management

---

## Q11
**问题**: `RetrievalTrace` 的构建条件是什么？**非 debug 模式下 (line 258, `stages != null`)，trace 是否完全不构建？** 生产 query 如何观察 Dense/lexical/RRF/Rerank/S2B 各阶段的真实状态？

**Why matters**: 演示时如果真的在执行全链路，但没有 trace 可选观察 → 无法自证"真在执行"。
**Risk**: MISSING OBSERVABILITY
**Required evidence**: RetrievalPipeline.executeDebug() vs execute() + RagQuery.debugMode()

---

## Q12
**问题**: 当前 `RagService.search(RagQuery)` 调用 `RetrievalPipeline.execute(query)`. 如果整个 pipeline 中任何一步抛未被 catch 的 exception (例如 PG 连接断开), **异常传播到哪里？前端收到的是什么 (500? 空数组? timeout?)** 是否有全局异常处理器包装 RAG 异常为 GracefullyDegradedResponse?

**Why matters**: 演示时如果 PG 断连或者 API 超时，用户体验是什么？
**Risk**: ERROR PATH GAP
**Required evidence**: KnowledgeController.search() + RagService + GlobalExceptionHandler
