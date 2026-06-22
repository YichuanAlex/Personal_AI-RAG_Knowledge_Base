package com.winning.ihs.agentic.modules.session.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/**
 * Session Mapper — annotation-based, SQLite-compatible SQL.
 * Bound to PG datasource via AgentrtDataSourceConfig @MapperScan.
 * SQL patterns use SQLite syntax (|| concat, datetime('now'), LIKE) but
 * remain compatible with PG for the bridge queries.
 * No @Mapper annotation; scanned by AgentrtDataSourceConfig @MapperScan.
 */
public interface AgenticSessionMapper {

    // ── Session queries ──

    @Select("""
            SELECT s.*, (SELECT COUNT(*) FROM agentrt_message m WHERE m.session_id = s.id) AS message_count
            FROM agentrt_session s
            WHERE s.id = #{sessionId}
            """)
    Map<String, Object> selectSessionById(@Param("sessionId") String sessionId);

    @Select("""
            <script>
            SELECT s.* FROM agentrt_session s
            WHERE 1=1
            <if test="keyword != null and keyword != ''">
                AND LOWER(s.title) LIKE LOWER('%' || #{keyword} || '%')
            </if>
            <if test="status != null">
                AND s.status = #{status}
            </if>
            <if test="directory != null and directory != ''">
                AND s.directory = #{directory}
            </if>
            <if test="ownerType == 'avatar'">
                AND s.directory LIKE '/avatar-%'
            </if>
            <if test="ownerType == 'agent'">
                AND s.directory LIKE '/agent-%'
            </if>
            ORDER BY s.updated_at DESC
            LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> selectSessions(@Param("keyword") String keyword,
                                              @Param("status") Integer status,
                                              @Param("directory") String directory,
                                              @Param("ownerType") String ownerType,
                                              @Param("size") int size,
                                              @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM agentrt_session s
            WHERE 1=1
            <if test="keyword != null and keyword != ''">
                AND LOWER(s.title) LIKE LOWER('%' || #{keyword} || '%')
            </if>
            <if test="status != null">
                AND s.status = #{status}
            </if>
            <if test="directory != null and directory != ''">
                AND s.directory = #{directory}
            </if>
            <if test="ownerType == 'avatar'">
                AND s.directory LIKE '/avatar-%'
            </if>
            <if test="ownerType == 'agent'">
                AND s.directory LIKE '/agent-%'
            </if>
            </script>
            """)
    int countSessions(@Param("keyword") String keyword,
                      @Param("status") Integer status,
                      @Param("directory") String directory,
                      @Param("ownerType") String ownerType);

    // ── Owner lookups ──

    @Select("""
            <script>
            SELECT avatar_instance_id, instance_name, avatar_code
            FROM agentrt_avatar_instance
            WHERE is_del = 0 AND avatar_instance_id IN
            <foreach item="id" collection="ids" open="(" separator="," close=")">
                #{id}
            </foreach>
            </script>
            """)
    List<Map<String, Object>> selectAvatarOwners(@Param("ids") List<Integer> ids);

    @Select("""
            <script>
            SELECT app_agent_id, agent_name, agent_code
            FROM agentrt_agent
            WHERE is_del = 0 AND (
                app_agent_id IN
                <foreach item="id" collection="ids" open="(" separator="," close=")">
                    #{id}
                </foreach>
                OR agent_code IN
                <foreach item="code" collection="codes" open="(" separator="," close=")">
                    #{code}
                </foreach>
            )
            </script>
            """)
    List<Map<String, Object>> selectAppAgentOwners(@Param("ids") List<Integer> ids,
                                                    @Param("codes") List<String> codes);

    // ── Session write operations ──

    @Insert("""
            INSERT INTO agentrt_session (id, user_id, project_id, directory, title, status, created_at, updated_at, data)
            VALUES (#{payload.id}, #{payload.userId}, #{payload.projectId}, #{payload.directory},
                    #{payload.title}, #{payload.status}, #{payload.createdAt}, #{payload.updatedAt}, #{payload.data})
            """)
    int insertSession(@Param("payload") Map<String, Object> payload);

    @Insert("""
            INSERT INTO agentrt_session (id, user_id, project_id, directory, title, status, created_at, updated_at, data)
            VALUES (#{payload.id}, #{payload.userId}, #{payload.projectId}, #{payload.directory},
                    #{payload.title}, #{payload.status}, #{payload.createdAt}, #{payload.updatedAt}, #{payload.data})
            ON CONFLICT (id) DO UPDATE SET
                title = #{payload.title},
                status = #{payload.status},
                updated_at = #{payload.updatedAt}
            """)
    int registerExistingSession(@Param("payload") Map<String, Object> payload);

    @Update("""
            UPDATE agentrt_session
            SET title = #{payload.title},
                status = #{payload.status},
                updated_at = #{payload.updatedAt}
            WHERE id = #{payload.id}
            """)
    int updateSession(@Param("payload") Map<String, Object> payload);

    // ── Cascade delete helpers ──

    @Delete("DELETE FROM agentrt_interact WHERE session_id = #{sessionId}")
    int deleteInteracts(@Param("sessionId") String sessionId);

    @Delete("DELETE FROM agentrt_compact WHERE session_id = #{sessionId}")
    int deleteCompacts(@Param("sessionId") String sessionId);

    @Delete("DELETE FROM agentrt_todo WHERE session_id = #{sessionId}")
    int deleteTodos(@Param("sessionId") String sessionId);

    @Delete("DELETE FROM agentrt_share WHERE session_id = #{sessionId}")
    int deleteShares(@Param("sessionId") String sessionId);

    @Delete("DELETE FROM agentrt_part WHERE session_id = #{sessionId}")
    int deleteParts(@Param("sessionId") String sessionId);

    @Delete("DELETE FROM agentrt_message WHERE session_id = #{sessionId}")
    int deleteMessages(@Param("sessionId") String sessionId);

    @Delete("DELETE FROM agentrt_session WHERE id = #{sessionId}")
    int deleteSession(@Param("sessionId") String sessionId);

    // ── Bridge queries ──

    @Select("""
            SELECT id, session_id, created_at, data
            FROM agentrt_message
            WHERE session_id = #{sessionId}
            ORDER BY created_at DESC
            LIMIT #{limit}
            """)
    List<Map<String, Object>> selectRecentMessages(@Param("sessionId") String sessionId,
                                                    @Param("limit") int limit);

    @Select("""
            SELECT id, session_id, created_at, updated_at, data
            FROM agentrt_message
            WHERE session_id = #{sessionId}
            ORDER BY created_at ASC
            """)
    List<Map<String, Object>> selectBridgeMessages(@Param("sessionId") String sessionId);

    @Select("""
            SELECT id, message_id, session_id, created_at, updated_at, data
            FROM agentrt_part
            WHERE session_id = #{sessionId}
            ORDER BY created_at ASC
            """)
    List<Map<String, Object>> selectBridgeParts(@Param("sessionId") String sessionId);

    @Select("""
            SELECT session_id, position, id, content, status, priority, source
            FROM agentrt_todo
            WHERE session_id = #{sessionId}
            ORDER BY position ASC
            """)
    List<Map<String, Object>> selectBridgeTodos(@Param("sessionId") String sessionId);

    @Select("""
            SELECT id, status FROM agentrt_session
            """)
    List<Map<String, Object>> selectSessionStatuses();
}
