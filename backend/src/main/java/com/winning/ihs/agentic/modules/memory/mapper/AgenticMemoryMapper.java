package com.winning.ihs.agentic.modules.memory.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/**
 * Memory Mapper — annotation-based, SQLite-compatible SQL.
 * Bound to PG datasource via AgentrtDataSourceConfig @MapperScan.
 * SQL patterns use SQLite syntax but remain compatible with PG.
 * No pgvector/similarity functions — embedding stored as TEXT, search uses LIKE.
 * No hospital_soid columns — single-user local deployment.
 * No @Mapper annotation; scanned by AgentrtDataSourceConfig @MapperScan.
 */
public interface AgenticMemoryMapper {

    // ── Aggregate queries ──

    @Select("""
            SELECT memory_type, COUNT(*) AS count, AVG(confidence) AS avg_confidence
            FROM agentrt_memory
            WHERE workspace_scope = #{directory}
              AND status = 'ACTIVE'
            GROUP BY memory_type
            """)
    List<Map<String, Object>> aggregateMemoriesByDirectory(@Param("directory") String directory);

    // ── Memory list & count ──

    @Select("""
            <script>
            SELECT id, user_id, workspace_scope, memory_type, content,
                   confidence, status, created_at, updated_at,
                   CASE WHEN embedding IS NOT NULL THEN 1 ELSE 0 END AS has_embedding
            FROM agentrt_memory
            WHERE workspace_scope = #{directory}
              AND status = 'ACTIVE'
            <if test="keyword != null and keyword != ''">
                AND LOWER(content) LIKE LOWER('%' || #{keyword} || '%')
            </if>
            <if test="type != null and type != ''">
                AND memory_type = #{type}
            </if>
            ORDER BY updated_at DESC
            LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> listMemories(@Param("directory") String directory,
                                           @Param("keyword") String keyword,
                                           @Param("type") String type,
                                           @Param("size") int size,
                                           @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*)
            FROM agentrt_memory
            WHERE workspace_scope = #{directory}
              AND status = 'ACTIVE'
            <if test="keyword != null and keyword != ''">
                AND LOWER(content) LIKE LOWER('%' || #{keyword} || '%')
            </if>
            <if test="type != null and type != ''">
                AND memory_type = #{type}
            </if>
            </script>
            """)
    int countMemories(@Param("directory") String directory,
                      @Param("keyword") String keyword,
                      @Param("type") String type);

    // ── Single memory ──

    @Select("""
            SELECT id, user_id, workspace_scope, memory_type, content, path,
                   confidence, status, metadata, source, description,
                   created_at, updated_at,
                   CASE WHEN embedding IS NOT NULL THEN 1 ELSE 0 END AS has_embedding
            FROM agentrt_memory
            WHERE id = #{id}
            """)
    Map<String, Object> findMemoryById(@Param("id") String id);

    // ── Scope path lookup ──

    @Select("""
            SELECT id, user_id, workspace_scope, memory_type, content, path,
                   confidence, status, metadata, created_at, updated_at,
                   CASE WHEN embedding IS NOT NULL THEN 1 ELSE 0 END AS has_embedding
            FROM agentrt_memory
            WHERE user_id = #{userId}
              AND workspace_scope = #{directory}
              AND path = #{path}
              AND status = 'ACTIVE'
            """)
    Map<String, Object> findMemoryByScopePath(@Param("userId") String userId,
                                               @Param("directory") String directory,
                                               @Param("path") String path);

    // ── Write operations ──

    @Insert("""
            INSERT INTO agentrt_memory (id, user_id, workspace_scope, memory_type, content,
                                        path, description, confidence, source, metadata,
                                        status, created_at, updated_at)
            VALUES (#{payload.id}, #{payload.userId}, #{payload.directory}, #{payload.memoryType},
                    #{payload.content}, #{payload.path}, #{payload.description},
                    #{payload.confidence}, #{payload.source}, #{payload.metadata},
                    'ACTIVE', datetime('now'), datetime('now'))
            """)
    int insertMemory(@Param("payload") Map<String, Object> payload);

    @Update("""
            <script>
            UPDATE agentrt_memory
            SET updated_at = datetime('now')
            <if test="payload.content != null">
                , content = #{payload.content}
            </if>
            <if test="payload.description != null">
                , description = #{payload.description}
            </if>
            <if test="payload.confidence != null">
                , confidence = #{payload.confidence}
            </if>
            </script>
            """)
    int updateMemory(@Param("payload") Map<String, Object> payload);

    @Delete("""
            DELETE FROM agentrt_memory WHERE id = #{id}
            """)
    int deleteMemory(@Param("id") String id);

    @Insert("""
            INSERT INTO agentrt_audit_log (operation, directory, user_id, path, source,
                                           confidence, content_snippet, timestamp)
            VALUES (#{payload.action}, #{payload.directory}, #{payload.userId},
                    #{payload.path}, #{payload.source}, #{payload.confidence},
                    #{payload.details}, datetime('now'))
            """)
    int insertAuditLog(@Param("payload") Map<String, Object> payload);

    // ── Memory archive ──

    @Select("""
            SELECT id, user_id, workspace_scope, memory_type, content,
                   archived_at, original_id, directory
            FROM agentrt_memory_archive
            WHERE directory = #{directory}
            ORDER BY archived_at DESC
            LIMIT #{size} OFFSET #{offset}
            """)
    List<Map<String, Object>> listArchives(@Param("directory") String directory,
                                           @Param("size") int size,
                                           @Param("offset") int offset);

    @Select("""
            SELECT COUNT(*)
            FROM agentrt_memory_archive
            WHERE directory = #{directory}
            """)
    int countArchives(@Param("directory") String directory);

    // ── Audit log ──

    @Select("""
            SELECT id, operation, directory, user_id, path, source,
                   confidence, content_snippet, timestamp
            FROM agentrt_audit_log
            WHERE directory = #{directory}
            ORDER BY timestamp DESC
            LIMIT #{limit}
            """)
    List<Map<String, Object>> listAudits(@Param("directory") String directory,
                                         @Param("limit") int limit);
}
