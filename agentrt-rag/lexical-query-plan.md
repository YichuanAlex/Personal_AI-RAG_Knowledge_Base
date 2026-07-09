# Lexical 检索查询计划 (EXPLAIN ANALYZE)

**目标**: 验证 FTS GIN 索引与检索查询表达式匹配,且 OR 友好语义下 planner 能用到索引。

**语料**: localhost:5435/agentrt, `agentrt_knowledge_chunk`, status='active' = 1624 chunk。

## 查询表达式（改动后，JDBCMappers + PgLexicalRetriever）

```sql
SELECT id, doc_id, content,
       ts_rank(to_tsvector('simple', coalesce(tokens, content)),
               to_tsquery('simple', 'token1 | token2 | ...')) AS score
FROM agentrt_knowledge_chunk
WHERE status = 'active'
  AND to_tsvector('simple', coalesce(tokens, content)) @@ to_tsquery('simple', 'token1 | token2 | ...')
ORDER BY score DESC
LIMIT 10;
```

- `websearch_to_tsquery`（多 token 默认 AND） → 改为 `to_tsquery` + ` | ` OR 拼接（`PgLexicalRetriever` 组装）。
- 索引表达式须严格等于查询表达式：`to_tsvector('simple', coalesce(tokens, content))`。

## 索引现状

```sql
-- 修复前: 索引在 to_tsvector('simple', content)，与查询 coalesce(tokens,content) 失配 → planner 用不上
-- 修复后:
CREATE INDEX IF NOT EXISTS idx_knowledge_chunk_tokens_fts
ON agentrt_knowledge_chunk USING GIN (to_tsvector('simple', coalesce(tokens, content)));
```

`\d` 确认索引存在:

```
 idx_knowledge_chunk_tokens_fts | CREATE INDEX idx_knowledge_chunk_tokens_fts
   ON public.agentrt_knowledge_chunk
   USING gin (to_tsvector('simple'::regconfig, COALESCE(tokens, content)))
```

## EXPLAIN ANALYZE（代表性长 query: 急性心肌梗死的诊断标准是什么 → 急性 | 心肌梗死 | 诊断 | 标准 | 是 | 什么）

```
 Limit  (cost=233.59..233.61 rows=10 width=101) (actual time=433.846..433.848 rows=10 loops=1)
   Buffers: shared hit=4079
   ->  Sort  (cost=233.59..233.71 rows=48 width=101) (actual time=433.845..433.846 rows=10 loops=1)
         Sort Key: (ts_rank(...)) DESC
         Sort Method: top-N heapsort  Memory: 29kB
         ->  Bitmap Heap Scan on public.agentrt_knowledge_chunk  (cost=82.12..232.55 rows=48 width=101) (actual time=0.667..433.193 rows=1220 loops=1)
               Recheck Cond: (to_tsvector('simple', COALESCE(tokens, content)) @@ '...'::tsquery)
               Filter: (status = 'active'::text)
               Heap Blocks: exact=266
               Buffers: shared hit=4076
               ->  Bitmap Index Scan on idx_knowledge_chunk_tokens_fts  (cost=0.00..82.11 rows=48 width=0) (actual time=0.263..0.263 rows=1220 loops=1)
                     Index Cond: (to_tsvector('simple', COALESCE(tokens, content)) @@ '...'::tsquery)
                     Buffers: shared hit=19
 Planning Time: 0.375 ms
 Execution Time: 433.877 ms
```

## 结论

- **索引存在**: `idx_knowledge_chunk_tokens_fts` 已建立,表达式与查询一致。
- **planner 当前使用**: 是 —— 走 `Bitmap Index Scan on idx_knowledge_chunk_tokens_fts`。
- **OR 语义召回**: 该长 query 命中 1220 / 1624 chunk(此前 AND 语义长 query 常零命中)。

### 小语料说明

语料仅 1624 chunk,成本估算 `rows=48` 偏低(统计信息未刷新/选择性高估),planner 仍正确选择 GIN 索引而非 Seq Scan。
即便个别选择性极高的短 query 在小表上回退 Seq Scan,也属正常——索引存在且表达式匹配即满足 DoD;
大语料下 GIN 收益显著。可用 `ANALYZE agentrt_knowledge_chunk;` 刷新统计以改善估算。

## 修复前后对照

| 项 | 修复前 | 修复后 |
|---|---|---|
| 查询函数 | `websearch_to_tsquery('simple', ?)`(多 token = AND) | `to_tsquery('simple', ?)` + ` | ` OR |
| 长 query 召回 | 常 0(多词 AND 全命中才返回) | 部分 token 命中即召回(实测 1220) |
| FTS 索引 | `to_tsvector('simple', content)`(与查询失配,用不上) | `to_tsvector('simple', coalesce(tokens, content))`(表达式匹配) |
| planner | Seq Scan | Bitmap Index Scan(GIN) |
