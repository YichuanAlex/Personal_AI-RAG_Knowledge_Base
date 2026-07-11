package com.winning.ihs.agentrt.rag.store;

import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/**
 * 知识库 MyBatis Mapper —— agentrt_knowledge_chunk + agentrt_knowledge_doc 表操作。
 * 复用主模块 pgvector / MyBatis 范式（VectorTypeHandler、HNSW 索引、<=> 余弦距离）。
 */
@Mapper
public interface KnowledgeMapper {

    // ==================== DDL / 建表 ====================

    @Update("""
        CREATE TABLE IF NOT EXISTS agentrt_knowledge_doc (
            doc_id           TEXT PRIMARY KEY,
            collection       TEXT NOT NULL DEFAULT 'default',
            workspace_scope  TEXT NOT NULL DEFAULT '',
            title            TEXT,
            source_uri       TEXT,
            full_text_ref    TEXT,
            metadata         JSONB DEFAULT '{}',
            ingested_at      TIMESTAMPTZ DEFAULT now()
        )
        """)
    void createDocTableIfAbsent();

    @Update("""
        CREATE TABLE IF NOT EXISTS agentrt_knowledge_chunk (
            id               TEXT PRIMARY KEY,
            doc_id           TEXT NOT NULL REFERENCES agentrt_knowledge_doc(doc_id) ON DELETE CASCADE,
            collection       TEXT NOT NULL DEFAULT 'default',
            workspace_scope  TEXT NOT NULL DEFAULT '',
            seq              INT NOT NULL DEFAULT 0,
            content          TEXT NOT NULL,
            context_prefix   TEXT,
            tokens           TEXT,
            embedding        vector(1024),
            token_count      INT DEFAULT 0,
            metadata         JSONB DEFAULT '{}',
            source_uri       TEXT,
            content_hash     TEXT,
            status           TEXT NOT NULL DEFAULT 'active',
            created_at       TIMESTAMPTZ DEFAULT now(),
            updated_at       TIMESTAMPTZ DEFAULT now()
        )
        """)
    void createChunkTableIfAbsent();

    /** HNSW 向量索引（复用主模块 hnsw vector_cosine_ops 范式）。 */
    @Update("""
        CREATE INDEX IF NOT EXISTS idx_knowledge_chunk_embedding
        ON agentrt_knowledge_chunk USING hnsw (embedding vector_cosine_ops)
        """)
    void createEmbeddingIndexIfAbsent();

    /** 复合查询索引。 */
    @Update("""
        CREATE INDEX IF NOT EXISTS idx_knowledge_chunk_filter
        ON agentrt_knowledge_chunk (collection, workspace_scope, status)
        """)
    void createFilterIndexIfAbsent();

    /** 全文索引。表达式须与检索查询一致: to_tsvector('simple', coalesce(tokens, content))。 */
    @Update("""
        CREATE INDEX IF NOT EXISTS idx_knowledge_chunk_tokens_fts
        ON agentrt_knowledge_chunk USING GIN (to_tsvector('simple', coalesce(tokens, content)))
        """)
    void createFtsIndexIfAbsent();

    /** 兼容旧表：为已有 agentrt_knowledge_chunk 表添加 tokens 列。 */
    @Update("""
        ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS tokens TEXT
        """)
    void ensureTokensColumn();

    // ==================== 写入 ====================

    @Insert("""
        INSERT INTO agentrt_knowledge_doc (doc_id, collection, workspace_scope, title, source_uri, full_text_ref, metadata, ingested_at)
        VALUES (#{docId}, #{collection}, #{workspaceScope}, #{title}, #{sourceUri}, #{fullTextRef},
                #{metadata}::jsonb, #{ingestedAt})
        ON CONFLICT (doc_id) DO UPDATE SET
            title = EXCLUDED.title,
            source_uri = EXCLUDED.source_uri,
            full_text_ref = EXCLUDED.full_text_ref,
            metadata = EXCLUDED.metadata,
            ingested_at = EXCLUDED.ingested_at
        """)
    void upsertDoc(KnowledgeDocEntity doc);

    @Insert("""
        INSERT INTO agentrt_knowledge_chunk (id, doc_id, collection, workspace_scope, seq,
            content, context_prefix, tokens, embedding, token_count,
            metadata, source_uri, content_hash, status, created_at, updated_at)
        VALUES (#{id}, #{docId}, #{collection}, #{workspaceScope}, #{seq},
            #{content}, #{contextPrefix}, #{tokens},
            #{embedding, typeHandler=com.winning.ihs.agentrt.rag.store.RagVectorTypeHandler},
            #{tokenCount}, #{metadata}::jsonb, #{sourceUri}, #{contentHash}, #{status}, #{createdAt}, #{updatedAt})
        ON CONFLICT (id) DO UPDATE SET
            content = EXCLUDED.content,
            context_prefix = EXCLUDED.context_prefix,
            tokens = EXCLUDED.tokens,
            embedding = EXCLUDED.embedding,
            token_count = EXCLUDED.token_count,
            metadata = EXCLUDED.metadata,
            source_uri = EXCLUDED.source_uri,
            content_hash = EXCLUDED.content_hash,
            status = EXCLUDED.status,
            updated_at = EXCLUDED.updated_at
        """)
    void upsertChunk(KnowledgeChunkEntity chunk);

    // ==================== 删除 ====================

    @Delete("""
        DELETE FROM agentrt_knowledge_chunk
        WHERE doc_id = #{docId}
          AND (workspace_scope = #{scope} OR #{scope} = '' OR workspace_scope = '')
          AND (collection = #{collection} OR #{collection} = '' OR collection = 'default')
        """)
    int deleteChunksByDoc(@Param("docId") String docId, @Param("scope") String scope, @Param("collection") String collection);

    @Delete("""
        DELETE FROM agentrt_knowledge_doc
        WHERE doc_id = #{docId}
          AND (workspace_scope = #{scope} OR #{scope} = '' OR workspace_scope = '')
          AND (collection = #{collection} OR #{collection} = '' OR collection = 'default')
        """)
    int deleteDoc(@Param("docId") String docId, @Param("scope") String scope, @Param("collection") String collection);

    // ==================== 向量检索 ====================

    @Select("""
        SELECT id, doc_id, content, context_prefix, metadata, source_uri,
               (1 - (embedding <=> #{queryVector}::vector)) AS score
        FROM agentrt_knowledge_chunk
        WHERE status = 'active'
          AND embedding IS NOT NULL
          AND (workspace_scope = #{scope} OR #{scope} = '' OR workspace_scope = '')
          AND (collection = #{collection} OR #{collection} = '' OR collection = 'default')
        ORDER BY embedding <=> #{queryVector}::vector
        LIMIT #{limit}
        """)
    List<KnowledgeChunkEntity> searchByVector(@Param("queryVector") String queryVector,
                                              @Param("limit") int limit,
                                              @Param("scope") String scope,
                                              @Param("collection") String collection);

    /** Phase 3: 带 metadata JSONB 过滤的向量检索。filters 如 {"disease":"糖尿病","department":"内分泌科"}。 */
    @Select("""
        <script>
        SELECT id, doc_id, content, context_prefix, metadata, source_uri,
               (1 - (embedding <=> #{queryVector}::vector)) AS score
        FROM agentrt_knowledge_chunk
        WHERE status = 'active'
          AND embedding IS NOT NULL
          AND (workspace_scope = #{scope} OR #{scope} = '' OR workspace_scope = '')
          AND (collection = #{collection} OR #{collection} = '' OR collection = 'default')
          <if test="filters != null">
            <foreach collection="filters.entrySet()" item="e">
              AND metadata @> ('{"' || #{e.key} || '":"' || #{e.value} || '"}')::jsonb
            </foreach>
          </if>
        ORDER BY embedding <=> #{queryVector}::vector
        LIMIT #{limit}
        </script>
        """)
    List<KnowledgeChunkEntity> searchByVectorFiltered(@Param("queryVector") String queryVector,
                                                       @Param("limit") int limit,
                                                       @Param("scope") String scope,
                                                       @Param("collection") String collection,
                                                       @Param("filters") Map<String, String> filters);

    // ==================== 全文检索（中文 BM25，jieba tokens） ====================

    @Select("""
        SELECT id, doc_id, content, context_prefix, metadata, source_uri,
               ts_rank(to_tsvector('simple', coalesce(tokens, content)),
                       to_tsquery('simple', #{tsquery})) AS score
        FROM agentrt_knowledge_chunk
        WHERE status = 'active'
          AND to_tsvector('simple', coalesce(tokens, content)) @@ to_tsquery('simple', #{tsquery})
          AND (workspace_scope = #{scope} OR #{scope} = '' OR workspace_scope = '')
          AND (collection = #{collection} OR #{collection} = '' OR collection = 'default')
        ORDER BY score DESC
        LIMIT #{limit}
        """)
    List<KnowledgeChunkEntity> searchByTokens(@Param("tsquery") String tsquery,
                                              @Param("limit") int limit,
                                              @Param("scope") String scope,
                                              @Param("collection") String collection);

    /** Phase 3: 带 metadata JSONB 过滤的 BM25 检索。 */
    @Select("""
        <script>
        SELECT id, doc_id, content, context_prefix, metadata, source_uri,
               ts_rank(to_tsvector('simple', coalesce(tokens, content)),
                       to_tsquery('simple', #{tsquery})) AS score
        FROM agentrt_knowledge_chunk
        WHERE status = 'active'
          AND to_tsvector('simple', coalesce(tokens, content)) @@ to_tsquery('simple', #{tsquery})
          AND (workspace_scope = #{scope} OR #{scope} = '' OR workspace_scope = '')
          AND (collection = #{collection} OR #{collection} = '' OR collection = 'default')
          <if test="filters != null">
            <foreach collection="filters.entrySet()" item="e">
              AND metadata @> ('{"' || #{e.key} || '":"' || #{e.value} || '"}')::jsonb
            </foreach>
          </if>
        ORDER BY score DESC
        LIMIT #{limit}
        </script>
        """)
    List<KnowledgeChunkEntity> searchByTokensFiltered(@Param("tsquery") String tsquery,
                                                       @Param("limit") int limit,
                                                       @Param("scope") String scope,
                                                       @Param("collection") String collection,
                                                       @Param("filters") Map<String, String> filters);

    /** 兼容旧：原始 PG 全文检索（content 直查，降级备用）。 */
    @Deprecated
    @Select("""
        SELECT id, doc_id, content, context_prefix, metadata, source_uri,
               ts_rank(to_tsvector('simple', content), plainto_tsquery('simple', #{query})) AS score
        FROM agentrt_knowledge_chunk
        WHERE status = 'active'
          AND to_tsvector('simple', content) @@ plainto_tsquery('simple', #{query})
          AND (workspace_scope = #{scope} OR #{scope} = '' OR workspace_scope = '')
          AND (collection = #{collection} OR #{collection} = '' OR collection = 'default')
        ORDER BY score DESC
        LIMIT #{limit}
        """)
    List<KnowledgeChunkEntity> searchByFts(@Param("query") String query,
                                           @Param("limit") int limit,
                                           @Param("scope") String scope,
                                           @Param("collection") String collection);

    // ==================== 去重 ====================

    @Select("""
        SELECT content_hash FROM agentrt_knowledge_chunk
        WHERE doc_id = #{docId}
          AND content_hash = #{hash}
        LIMIT 1
        """)
    String findDuplicateHash(@Param("docId") String docId, @Param("hash") String hash);

    // ==================== Small-to-Big 相邻 chunk 查询 ====================

    /** Phase 2 Small-to-Big: 取同 doc 内指定 seq 范围的相邻 chunk，按 seq 排序。 */
    @Select("""
        SELECT id, doc_id, content, context_prefix, metadata, source_uri
        FROM agentrt_knowledge_chunk
        WHERE doc_id = #{docId}
          AND status = 'active'
          AND seq >= #{minSeq}
          AND seq <= #{maxSeq}
          AND (workspace_scope = #{scope} OR #{scope} = '' OR workspace_scope = '')
          AND (collection = #{collection} OR #{collection} = '' OR collection = 'default')
        ORDER BY seq
        """)
    List<KnowledgeChunkEntity> getAdjacentChunks(@Param("docId") String docId,
                                                  @Param("minSeq") int minSeq,
                                                  @Param("maxSeq") int maxSeq,
                                                  @Param("scope") String scope,
                                                  @Param("collection") String collection);

    /** Phase 3.5 批量查相邻chunk：docIds + minSeq/maxSeq 一起查，一次SQL替代N次。 */
    @Select("""
        <script>
        SELECT id, doc_id, content, context_prefix, metadata, source_uri
        FROM agentrt_knowledge_chunk
        WHERE status = 'active'
          AND (workspace_scope = #{scope} OR #{scope} = '' OR workspace_scope = '')
          AND (collection = #{collection} OR #{collection} = '' OR collection = 'default')
          AND (
            <foreach collection="ranges" item="r" separator=" OR ">
              (doc_id = #{r.docId} AND seq &gt;= #{r.minSeq} AND seq &lt;= #{r.maxSeq})
            </foreach>
          )
        ORDER BY doc_id, seq
        </script>
        """)
    List<KnowledgeChunkEntity> getAdjacentChunksBatch(@Param("ranges") java.util.List<java.util.Map<String, Object>> ranges,
                                                       @Param("scope") String scope,
                                                       @Param("collection") String collection);

    // ==================== 文档列表 ====================

    @Select("""
        <script>
        SELECT d.doc_id, d.title, d.collection, d.workspace_scope, d.source_uri,
               d.ingested_at AS created_at, d.ingested_at AS updated_at,
               (SELECT string_agg(c.content, E'\n\n---\n\n' ORDER BY c.seq)
                FROM agentrt_knowledge_chunk c
                WHERE c.doc_id = d.doc_id AND c.status = 'active') AS summary,
               (SELECT count(*) FROM agentrt_knowledge_chunk c
                WHERE c.doc_id = d.doc_id AND c.status = 'active') AS chunk_count
        FROM agentrt_knowledge_doc d
        WHERE 1=1
          <if test="collection != null and collection != ''">
            AND d.collection = #{collection}
          </if>
          <if test="scope != null and scope != ''">
            AND (d.workspace_scope = #{scope} OR d.workspace_scope = '')
          </if>
          <if test="keyword != null and keyword != ''">
            AND (d.title ILIKE '%' || #{keyword} || '%'
                 OR EXISTS (SELECT 1 FROM agentrt_knowledge_chunk c
                             WHERE c.doc_id = d.doc_id AND c.content ILIKE '%' || #{keyword} || '%'))
          </if>
        ORDER BY d.ingested_at DESC
        LIMIT #{limit} OFFSET #{offset}
        </script>
        """)
    List<KnowledgeDocRow> listDocs(@Param("collection") String collection,
                                   @Param("scope") String scope,
                                   @Param("keyword") String keyword,
                                   @Param("offset") int offset,
                                   @Param("limit") int limit);

    @Select("""
        <script>
        SELECT count(*)
        FROM agentrt_knowledge_doc d
        WHERE 1=1
          <if test="collection != null and collection != ''">
            AND d.collection = #{collection}
          </if>
          <if test="scope != null and scope != ''">
            AND (d.workspace_scope = #{scope} OR d.workspace_scope = '')
          </if>
          <if test="keyword != null and keyword != ''">
            AND (d.title ILIKE '%' || #{keyword} || '%'
                 OR EXISTS (SELECT 1 FROM agentrt_knowledge_chunk c
                             WHERE c.doc_id = d.doc_id AND c.content ILIKE '%' || #{keyword} || '%'))
          </if>
        </script>
        """)
    int countDocs(@Param("collection") String collection,
                  @Param("scope") String scope,
                  @Param("keyword") String keyword);
}
