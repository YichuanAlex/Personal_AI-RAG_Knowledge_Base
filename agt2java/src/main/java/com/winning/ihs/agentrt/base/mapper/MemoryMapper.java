package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.AuditLog;
import com.winning.ihs.agentrt.core.memory.ColdStorage;
import org.apache.ibatis.annotations.*;
import java.util.List;

/**
    * 记忆数据 Mapper — agentrt_memory 表的 CRUD + Hybrid Search 操作
    * 13字段数据模型：8基础 + 5新增(type · description · confidence · embedding · source)
 */
@Mapper
public interface MemoryMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";
    String VEC = "com.winning.ihs.agentrt.base.mybatis.VectorTypeHandler";

    /** 静态实例引用，供非 Spring 管理类访问 */
    MemoryMapper INSTANCE = null;

    /** 按目录、用户和路径查询记忆条目 */
    @Select("SELECT * FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId} "
            + "AND workspace_scope = #{workspaceScope} AND path = #{path}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "embeddingVector", column = "embedding", typeHandler = com.winning.ihs.agentrt.base.mybatis.VectorTypeHandler.class),
        @Result(property = "workspaceScope", column = "workspace_scope")
    })
    Memory getByPath(@Param("directory") String directory, @Param("userId") String userId,
                     @Param("workspaceScope") String workspaceScope, @Param("path") String path);

    /** 按目录和用户列出记忆条目（不含 content） */
    @Select("SELECT id, directory, user_id, path, type, description, confidence, source, content_hash, created_at, updated_at FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Memory> listByDirectory(@Param("directory") String directory, @Param("userId") String userId);

    /** 按用户列出记忆条目（不限目录） — preload场景 */
    @Select("SELECT id, directory, user_id, workspace_scope, path, type, description, confidence, source, content_hash, created_at, updated_at FROM agentrt_memory WHERE user_id = #{userId}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Memory> listByUser(@Param("userId") String userId);

    /** 按目录和用户列出所有记忆路径 */
    @Select("SELECT path FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId}")
    List<String> listPaths(@Param("directory") String directory, @Param("userId") String userId);

    /** 按类型列出记忆条目 */
    @Select("SELECT id, directory, user_id, path, type, description, confidence, source, content_hash, created_at, updated_at FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId} AND type = #{type}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Memory> listByType(@Param("directory") String directory, @Param("userId") String userId, @Param("type") String type);

    /** 插入或更新记忆条目（UPSERT：冲突时更新内容+新字段+embedding） */
    @Insert("INSERT INTO agentrt_memory (id, directory, user_id, workspace_scope, path, content, content_tokens, content_hash, " +
            "type, description, confidence, embedding, source, created_at, updated_at) " +
            "VALUES (#{id}, #{directory}, #{userId}, #{workspaceScope}, #{path}, #{content}, #{contentTokens}, #{contentHash}, " +
            "#{typeString}, #{description}, #{confidence}, " +
            "#{embedding, typeHandler=" + VEC + "}::vector, #{source}, " +
            "#{createdAt, typeHandler=" + CHAR19 + "}, #{updatedAt, typeHandler=" + CHAR19 + "}) " +
            "ON CONFLICT (directory, user_id, workspace_scope, path) DO UPDATE SET " +
            "content = #{content}, content_tokens = #{contentTokens}, content_hash = #{contentHash}, " +
            "type = #{typeString}, description = #{description}, confidence = #{confidence}, " +
            "embedding = #{embedding, typeHandler=" + VEC + "}::vector, source = #{source}, " +
            "updated_at = #{updatedAt, typeHandler=" + CHAR19 + "}")
    void insertOrUpdate(Memory memory);

    /** 更新记忆内容+新字段+embedding */
    @Update("UPDATE agentrt_memory SET content = #{content}, content_tokens = #{contentTokens}, " +
            "content_hash = #{contentHash}, type = #{typeString}, description = #{description}, " +
            "confidence = #{confidence}, embedding = #{embedding, typeHandler=" + VEC + "}::vector, " +
            "source = #{source}, updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} WHERE id = #{id}")
    void updateContent(Memory memory);

    /** 更新置信度 */
    @Update("UPDATE agentrt_memory SET confidence = #{confidence}, updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} WHERE id = #{id}")
    void updateConfidence(@Param("id") String id, @Param("confidence") Double confidence, @Param("updatedAt") Long updatedAt);

    /** 按 ID 删除记忆条目 */
    @Delete("DELETE FROM agentrt_memory WHERE id = #{id}")
    void delete(@Param("id") String id);

    /** 按目录、用户和路径删除记忆条目 */
    @Delete("DELETE FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId} "
            + "AND workspace_scope = #{workspaceScope} AND path = #{path}")
    void deleteByPath(@Param("directory") String directory, @Param("userId") String userId,
                      @Param("workspaceScope") String workspaceScope, @Param("path") String path);

    // ── Hybrid Search 方法签名（Phase 1 实现 SQL） ──

    /** 向量相似度搜索（pgvector cosine） — 限定directory和userId */
    @Select("SELECT id, directory, user_id, path, content, type, description, confidence, source, content_hash, created_at, updated_at, " +
            "1 - (embedding <=> #{queryVector}::vector) AS score " +
            "FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId} AND embedding IS NOT NULL " +
            "ORDER BY embedding <=> #{queryVector}::vector LIMIT #{maxResults}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "embeddingVector", column = "embedding", typeHandler = com.winning.ihs.agentrt.base.mybatis.VectorTypeHandler.class)
    })
    List<Memory> searchByVector(@Param("directory") String directory, @Param("userId") String userId,
                                @Param("queryVector") String queryVector, @Param("maxResults") int maxResults);

    /** 向量相似度搜索 — preload：当前 workspace + global */
    @Select("SELECT id, directory, user_id, workspace_scope, path, content, type, description, confidence, source, content_hash, created_at, updated_at, " +
            "1 - (embedding <=> #{queryVector}::vector) AS score " +
            "FROM agentrt_memory WHERE user_id = #{userId} AND embedding IS NOT NULL "
            + "AND (workspace_scope = '' OR workspace_scope = 'global' OR workspace_scope = #{workspaceScope}) "
            + "ORDER BY embedding <=> #{queryVector}::vector LIMIT #{maxResults}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "embeddingVector", column = "embedding", typeHandler = com.winning.ihs.agentrt.base.mybatis.VectorTypeHandler.class),
        @Result(property = "workspaceScope", column = "workspace_scope")
    })
    List<Memory> searchByVectorScoped(@Param("userId") String userId, @Param("workspaceScope") String workspaceScope,
                                      @Param("queryVector") String queryVector, @Param("maxResults") int maxResults);

    /** 全文搜索（pg_trgm BM25） — 限定directory和userId */
    @Select("SELECT id, directory, user_id, path, content, type, description, confidence, source, content_hash, created_at, updated_at, " +
            "similarity(content, #{query}::text) + similarity(description, #{query}::text) AS score " +
            "FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId} " +
            "AND (content % #{query}::text OR description % #{query}::text) " +
            "ORDER BY similarity(content, #{query}::text) + similarity(description, #{query}::text) DESC LIMIT #{maxResults}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Memory> searchByTrgm(@Param("directory") String directory, @Param("userId") String userId,
                              @Param("query") String query, @Param("maxResults") int maxResults);

    /** 全文搜索（pg_trgm BM25） — preload：当前 workspace + global */
    @Select("SELECT id, directory, user_id, workspace_scope, path, content, type, description, confidence, source, content_hash, created_at, updated_at, " +
            "similarity(content, #{query}::text) + similarity(description, #{query}::text) AS score " +
            "FROM agentrt_memory WHERE user_id = #{userId} "
            + "AND (workspace_scope = '' OR workspace_scope = 'global' OR workspace_scope = #{workspaceScope}) "
            + "AND (content % #{query}::text OR description % #{query}::text) " +
            "ORDER BY similarity(content, #{query}::text) + similarity(description, #{query}::text) DESC LIMIT #{maxResults}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "workspaceScope", column = "workspace_scope")
    })
    List<Memory> searchByTrgmScoped(@Param("userId") String userId, @Param("workspaceScope") String workspaceScope,
                                    @Param("query") String query, @Param("maxResults") int maxResults);

    // ── ILIKE 降级搜索（pg_trgm 不可用时使用） ──

    /** ILIKE关键词搜索 — 限定directory和userId，pg_trgm不可用时的降级方案 */
    @Select("SELECT id, directory, user_id, path, content, type, description, confidence, source, content_hash, created_at, updated_at " +
            "FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId} " +
            "AND (content ILIKE #{queryPattern} OR description ILIKE #{queryPattern}) " +
            "ORDER BY updated_at DESC LIMIT #{maxResults}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Memory> searchByIlike(@Param("directory") String directory, @Param("userId") String userId,
                                @Param("queryPattern") String queryPattern, @Param("maxResults") int maxResults);

    /** ILIKE — preload：当前 workspace + global */
    @Select("SELECT id, directory, user_id, workspace_scope, path, content, type, description, confidence, source, content_hash, created_at, updated_at " +
            "FROM agentrt_memory WHERE user_id = #{userId} "
            + "AND (workspace_scope = '' OR workspace_scope = 'global' OR workspace_scope = #{workspaceScope}) "
            + "AND (content ILIKE #{queryPattern} OR description ILIKE #{queryPattern}) " +
            "ORDER BY updated_at DESC LIMIT #{maxResults}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "workspaceScope", column = "workspace_scope")
    })
    List<Memory> searchByIlikeScoped(@Param("userId") String userId, @Param("workspaceScope") String workspaceScope,
                                     @Param("queryPattern") String queryPattern, @Param("maxResults") int maxResults);

    /** 创建 pg_trgm 扩展（若尚未安装） */
    @Update("CREATE EXTENSION IF NOT EXISTS pg_trgm")
    void createPgTrgmExtension();

    /** 查找 embedding 为 NULL 的记忆条目（补齐用） */
    @Select("SELECT id, directory, user_id, workspace_scope, path, content FROM agentrt_memory WHERE embedding IS NULL LIMIT #{limit}")
    List<Memory> findNullEmbedding(@Param("limit") int limit);

    /** 查找所有记忆(用于衰减持久化) — 含confidence/type/source/updatedAt */
    @Select("SELECT id, directory, user_id, workspace_scope, path, content, type, description, confidence, source, content_hash, created_at, updated_at FROM agentrt_memory WHERE user_id = #{userId}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "workspaceScope", column = "workspace_scope")
    })
    List<Memory> findAllForDecay(@Param("userId") String userId);

    /** 查找所有不重复的userId — 用于遍历所有用户的衰减/归档 */
    @Select("SELECT DISTINCT user_id FROM agentrt_memory")
    List<String> listAllUserIds();

    /** 按置信度和无引用天数归档冷记忆 — cutoffTimeFormatted为CHAR(19)格式字符串 */
    @Select("SELECT * FROM agentrt_memory WHERE confidence < #{minConf} AND updated_at < #{cutoffTimeFormatted} LIMIT #{maxResults}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "embeddingVector", column = "embedding", typeHandler = com.winning.ihs.agentrt.base.mybatis.VectorTypeHandler.class)
    })
    List<Memory> findColdMemories(@Param("minConf") double minConf, @Param("cutoffTimeFormatted") String cutoffTimeFormatted, @Param("maxResults") int maxResults);

    // ── 旁路审计方法（Phase 3-4） ──

    /** 插入审计日志记录 — timestampFormatted为CHAR(19)格式字符串 */
    @Insert("INSERT INTO agentrt_audit_log (id, operation, directory, user_id, path, source, confidence, content_snippet, timestamp) " +
            "VALUES (#{id}, #{operation}, #{directory}, #{userId}, #{path}, #{source}, #{confidence}, #{contentSnippet}, #{timestampFormatted})")
    void insertAuditLog(AuditLog.AuditRecord record);

    /** 按用户查询审计日志 */
    @Select("SELECT * FROM agentrt_audit_log WHERE user_id = #{userId} ORDER BY timestamp DESC LIMIT 100")
    List<AuditLog.AuditRecord> queryAuditLogByUserId(@Param("userId") String userId);

    /** 按路径查询审计日志 */
    @Select("SELECT * FROM agentrt_audit_log WHERE path = #{path} ORDER BY timestamp DESC LIMIT 100")
    List<AuditLog.AuditRecord> queryAuditLogByPath(@Param("path") String path);

    // ── 冷存储归档方法（Phase 8-3） ──

    /** 插入归档记录 — 含source字段，archivedAtFormatted为CHAR(19)格式字符串 */
    @Insert("INSERT INTO agentrt_memory_archive (id, original_id, original_path, content, confidence, type, " +
            "source, directory, user_id, archived_at) " +
            "VALUES (#{id}, #{originalId}, #{originalPath}, #{content}, #{confidence}, #{type}, " +
            "#{source}, #{directory}, #{userId}, #{archivedAtFormatted})")
    void insertArchive(ColdStorage.ArchiveRecord record);

    /** 查询归档记录(180天内) — cutoffTimeFormatted为CHAR(19)格式字符串 */
    @Select("SELECT * FROM agentrt_memory_archive WHERE user_id = #{userId} " +
            "AND archived_at > #{cutoffTimeFormatted} ORDER BY archived_at DESC LIMIT #{maxResults}")
    List<ColdStorage.ArchiveRecord> queryArchive(@Param("userId") String userId,
                                                  @Param("cutoffTimeFormatted") String cutoffTimeFormatted,
                                                  @Param("maxResults") int maxResults);

    /** 删除超期归档记录(>expiryDays天) — expiryTimeFormatted为CHAR(19)格式字符串 */
    @Delete("DELETE FROM agentrt_memory_archive WHERE archived_at < #{expiryTimeFormatted}")
    int deleteExpiredArchive(@Param("expiryTimeFormatted") String expiryTimeFormatted);
}