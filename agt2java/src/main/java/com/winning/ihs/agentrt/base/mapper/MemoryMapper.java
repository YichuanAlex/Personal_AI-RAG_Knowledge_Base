package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.Memory;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface MemoryMapper {

    // --- CRUD ---

    @Insert("""
        INSERT INTO agentrt_memory (id, user_id, workspace_scope, memory_type, content, embedding, confidence, status, metadata, created_at, updated_at)
        VALUES (#{id}, #{userId}, #{workspaceScope}, #{memoryType}, #{content},
                #{embeddingVector, typeHandler=com.winning.ihs.agentrt.base.mybatis.VectorTypeHandler},
                #{confidence}, #{status}, #{metadata, typeHandler=com.winning.ihs.agentrt.base.mybatis.JsonbTypeHandler},
                #{createdAt, typeHandler=com.winning.ihs.agentrt.base.mybatis.TimestamptzInstantTypeHandler},
                #{updatedAt, typeHandler=com.winning.ihs.agentrt.base.mybatis.TimestamptzInstantTypeHandler})
        """)
    void insert(Memory memory);

    @Update("""
        UPDATE agentrt_memory
        SET content = #{content}, embedding = #{embeddingVector, typeHandler=com.winning.ihs.agentrt.base.mybatis.VectorTypeHandler},
            confidence = #{confidence}, status = #{status}, metadata = #{metadata, typeHandler=com.winning.ihs.agentrt.base.mybatis.JsonbTypeHandler},
            updated_at = #{updatedAt, typeHandler=com.winning.ihs.agentrt.base.mybatis.TimestamptzInstantTypeHandler}
        WHERE id = #{id}
        """)
    void update(Memory memory);

    @Select("SELECT * FROM agentrt_memory WHERE id = #{id}")
    Memory findById(@Param("id") String id);

    @Delete("DELETE FROM agentrt_memory WHERE id = #{id}")
    void deleteById(@Param("id") String id);

    // --- Pin 加载 ---

    @Select("""
        SELECT * FROM agentrt_memory
        WHERE user_id = #{userId} AND workspace_scope = '' AND status = 'ACTIVE'
          AND memory_type IN ('IDENTITY', 'PREFERENCE')
        ORDER BY CASE memory_type WHEN 'IDENTITY' THEN 0 ELSE 1 END, confidence DESC
        LIMIT #{limit}
        """)
    List<Memory> findPin(@Param("userId") String userId, @Param("limit") int limit);

    // --- 向量检索（scoped） ---

    @Select("""
        SELECT *, (1 - (embedding <=> #{queryVector}::vector)) * confidence AS score
        FROM agentrt_memory
        WHERE user_id = #{userId}
          AND (workspace_scope = #{workspaceScope} OR workspace_scope = '')
          AND status = 'ACTIVE'
          AND embedding IS NOT NULL
        ORDER BY embedding <=> #{queryVector}::vector
        LIMIT #{maxResults}
        """)
    List<Memory> searchByVectorScoped(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("queryVector") String queryVector,
        @Param("maxResults") int maxResults);

    // --- 文本检索（scoped） --—

    @Select("""
        SELECT *, similarity(content, #{query}) AS score
        FROM agentrt_memory
        WHERE user_id = #{userId}
          AND (workspace_scope = #{workspaceScope} OR workspace_scope = '')
          AND status = 'ACTIVE'
          AND content ILIKE '%' || #{query} || '%'
        ORDER BY score DESC
        LIMIT #{maxResults}
        """)
    List<Memory> searchByTextScoped(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("query") String query,
        @Param("maxResults") int maxResults);

    // --- Hybrid 检索（向量 + 文本融合排序，Preload 用） ---
    // Spec §6.5：「cosine × 0.7 + text_rank × 0.3 × confidence 融合排序」

    @Select("""
        SELECT *,
          ((1 - (embedding <=> #{queryVector}::vector)) * 0.7
           + similarity(content, #{query}) * 0.3) * confidence AS score
        FROM agentrt_memory
        WHERE user_id = #{userId}
          AND (workspace_scope = #{workspaceScope} OR workspace_scope = '')
          AND status = 'ACTIVE'
          AND embedding IS NOT NULL
        ORDER BY score DESC
        LIMIT #{maxResults}
        """)
    List<Memory> searchHybridScoped(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("queryVector") String queryVector,
        @Param("query") String query,
        @Param("maxResults") int maxResults);

    // --- 带类型过滤的检索 ---
    // 注意：types 和 status 用 ${} 拼接（需上层做白名单校验防注入）

    @Select("""
        SELECT * FROM agentrt_memory
        WHERE user_id = #{userId}
          AND (workspace_scope = #{workspaceScope} OR workspace_scope = '')
          AND status IN (${status})
          AND memory_type IN (${types})
          AND embedding IS NOT NULL
        ORDER BY (1 - (embedding <=> #{queryVector}::vector)) DESC
        LIMIT #{maxResults}
        """)
    List<Memory> searchFiltered(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("queryVector") String queryVector,
        @Param("types") String types,
        @Param("status") String status,
        @Param("maxResults") int maxResults);

    // --- 画像 ---

    @Select("""
        SELECT * FROM agentrt_memory
        WHERE user_id = #{userId} AND workspace_scope = #{workspaceScope}
          AND memory_type = 'PROJECT_PORTRAIT' AND status = 'ACTIVE'
        LIMIT 1
        """)
    Memory findPortrait(@Param("userId") String userId, @Param("workspaceScope") String workspaceScope);

    // --- 去重 ---

    @Select("""
        SELECT *, (1 - (embedding <=> #{queryVector}::vector)) AS score
        FROM agentrt_memory
        WHERE user_id = #{userId} AND workspace_scope = #{workspaceScope}
          AND memory_type = #{memoryType} AND status = 'ACTIVE'
          AND embedding IS NOT NULL
        ORDER BY embedding <=> #{queryVector}::vector
        LIMIT 1
        """)
    Memory findSimilar(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("memoryType") String memoryType,
        @Param("queryVector") String queryVector);

    // --- 批量衰减 ---

    @Update("""
        UPDATE agentrt_memory
        SET confidence = confidence * (1 - #{lambda} * EXTRACT(EPOCH FROM (now() - updated_at)) / 86400.0)
        WHERE status = 'ACTIVE' AND memory_type IN (${types})
        """)
    int batchDecay(@Param("types") String types, @Param("lambda") double lambda);

    // --- 归档 ---

    @Update("""
        UPDATE agentrt_memory SET status = 'ARCHIVED', updated_at = now()
        WHERE status = 'ACTIVE' AND confidence < #{threshold}
          AND created_at < now() - make_interval(days => #{minAgeDays})
        """)
    int archiveDecayed(@Param("threshold") double threshold, @Param("minAgeDays") int minAgeDays);

    @Delete("""
        DELETE FROM agentrt_memory
        WHERE status = 'ARCHIVED' AND updated_at < now() - make_interval(days => #{maxAgeDays})
        """)
    int deleteExpiredArchived(@Param("maxAgeDays") int maxAgeDays);

    @Update("UPDATE agentrt_memory SET status = 'ARCHIVED', updated_at = now() WHERE id = #{id}")
    void archiveById(@Param("id") String id);

    @Update({
        "<script>",
        "UPDATE agentrt_memory SET updated_at = now(), confidence = LEAST(confidence + 0.01, 1.0)",
        "WHERE id IN",
        "<foreach item='id' collection='ids' open='(' separator=',' close=')'>",
        "#{id}",
        "</foreach>",
        "</script>"
    })
    void touchAccessed(@Param("ids") List<String> ids);

    // --- 短期记忆（沉淀用） --—

    @Select("""
        SELECT * FROM agentrt_memory
        WHERE user_id = #{userId} AND workspace_scope = #{workspaceScope}
          AND memory_type IN ('PROJECT_JOURNAL', 'PROJECT_LESSON')
          AND status = 'ACTIVE'
        ORDER BY updated_at DESC
        """)
    List<Memory> findActiveShortTerm(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope);

    /** 向量检索短期记忆（沉淀相关性检测用） */
    @Select("""
        SELECT *, (1 - (embedding <=> #{queryVector}::vector)) * confidence AS score
        FROM agentrt_memory
        WHERE user_id = #{userId}
          AND (workspace_scope = #{workspaceScope} OR workspace_scope = '')
          AND memory_type IN ('PROJECT_JOURNAL', 'PROJECT_LESSON')
          AND status = 'ACTIVE'
          AND embedding IS NOT NULL
        ORDER BY score DESC
        LIMIT #{maxResults}
        """)
    List<Memory> searchShortTermByVector(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("queryVector") String queryVector,
        @Param("maxResults") int maxResults);

    @Select("""
        SELECT DISTINCT user_id, workspace_scope
        FROM agentrt_memory
        WHERE memory_type IN ('PROJECT_JOURNAL', 'PROJECT_LESSON')
          AND status = 'ACTIVE'
        """)
    List<Memory> findDistinctWorkspaceGroups();

    /** 获取所有有 ACTIVE 记忆的 workspace 分组（全类型，去重用） */
    @Select("""
        SELECT DISTINCT user_id, workspace_scope
        FROM agentrt_memory
        WHERE status = 'ACTIVE' AND embedding IS NOT NULL
        """)
    List<Memory> findAllActiveWorkspaceGroups();

    // --- 当日计数 --—

    @Select("""
        SELECT COUNT(*) FROM agentrt_memory
        WHERE user_id = #{userId} AND workspace_scope = #{workspaceScope}
          AND memory_type = #{memoryType}
          AND created_at >= CURRENT_DATE
        """)
    int countTodayByType(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("memoryType") String memoryType);

    /** 获取某 scope 下所有 ACTIVE 记忆（去重用） */
    @Select("""
        SELECT * FROM agentrt_memory
        WHERE user_id = #{userId} AND workspace_scope = #{workspaceScope}
          AND status = 'ACTIVE' AND embedding IS NOT NULL
        ORDER BY memory_type, updated_at DESC
        LIMIT #{limit}
        """)
    List<Memory> findActiveByScope(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("limit") int limit);

    /** 用户全部 ACTIVE 记忆（不限 workspaceScope，不含 embedding 过滤） */
    @Select("""
        SELECT * FROM agentrt_memory
        WHERE user_id = #{userId} AND status = 'ACTIVE'
        ORDER BY updated_at DESC
        LIMIT #{limit}
        """)
    List<Memory> findAllActiveByUser(@Param("userId") String userId, @Param("limit") int limit);

    /** 跨 scope 混合搜索 */
    @Select({
        "<script>",
        "SELECT *,",
        "  ((1 - (embedding &lt;=&gt; #{queryVector}::vector)) * 0.7",
        "   + similarity(content, #{query}) * 0.3) * confidence AS score",
        "FROM agentrt_memory",
        "WHERE user_id = #{userId} AND status = 'ACTIVE' AND embedding IS NOT NULL",
        "<if test='types != null and types != \"\"'>",
        "  AND memory_type IN (${types})",
        "</if>",
        "ORDER BY score DESC",
        "LIMIT #{maxResults}",
        "</script>"
    })
    List<Memory> searchAllByUser(
        @Param("userId") String userId,
        @Param("queryVector") String queryVector,
        @Param("query") String query,
        @Param("types") String types,
        @Param("maxResults") int maxResults);

    /** 跨 scope 纯文本搜索（embedding 不可用时降级） */
    @Select({
        "<script>",
        "SELECT *, similarity(content, #{query}) * confidence AS score",
        "FROM agentrt_memory",
        "WHERE user_id = #{userId} AND status = 'ACTIVE'",
        "  AND content ILIKE '%' || #{query} || '%'",
        "<if test='types != null and types != \"\"'>",
        "  AND memory_type IN (${types})",
        "</if>",
        "ORDER BY score DESC",
        "LIMIT #{maxResults}",
        "</script>"
    })
    List<Memory> searchAllByText(
        @Param("userId") String userId,
        @Param("query") String query,
        @Param("types") String types,
        @Param("maxResults") int maxResults);

    // --- 补 embedding --—

    @Select("SELECT * FROM agentrt_memory WHERE embedding IS NULL LIMIT #{limit}")
    List<Memory> findNullEmbedding(@Param("limit") int limit);

    // --- 向量索引 --—

    /** 创建 HNSW 向量索引（如不存在）。hnsw 比 ivfflat 更适合实时查询，不需要先有数据。 */
    @Update("""
        CREATE INDEX IF NOT EXISTS idx_memory_embedding
        ON agentrt_memory USING hnsw (embedding vector_cosine_ops)
        """)
    void createEmbeddingIndexIfAbsent();

    // --- Audit Log（保留） ---

    @Insert("""
        INSERT INTO agentrt_audit_log (operation, directory, user_id, path, source, confidence, content_snippet, timestamp)
        VALUES (#{operation}, #{directory}, #{userId}, #{path}, #{source}, #{confidence}, #{contentSnippet}, #{timestamp})
        """)
    void insertAuditLog(@Param("operation") String operation, @Param("directory") String directory,
                        @Param("userId") String userId, @Param("path") String path,
                        @Param("source") String source, @Param("confidence") Double confidence,
                        @Param("contentSnippet") String contentSnippet, @Param("timestamp") String timestamp);
}
