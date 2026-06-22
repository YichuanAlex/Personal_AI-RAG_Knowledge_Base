package com.winning.ihs.agentic.modules.mcp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winning.ihs.agentic.modules.mcp.entity.McpServiceEntity;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

public interface McpMapper extends BaseMapper<McpServiceEntity> {

    // ── Query ──

    @Select("""
            <script>
            SELECT * FROM agentcc_mcp_service WHERE is_del = 0
            <if test="keyword != null and keyword != ''">
                AND (LOWER(service_name) LIKE LOWER('%' || #{keyword} || '%')
                     OR LOWER(service_code) LIKE LOWER('%' || #{keyword} || '%'))
            </if>
            <if test="serviceType != null and serviceType != ''">
                AND service_type = #{serviceType}
            </if>
            <if test="serviceStatus != null">
                AND service_status = #{serviceStatus}
            </if>
            <if test="resourceScope != null and resourceScope != ''">
                AND resource_scope = #{resourceScope}
            </if>
            ORDER BY created_at DESC
            LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> selectMcpServices(
            @Param("keyword") String keyword,
            @Param("serviceType") String serviceType,
            @Param("serviceStatus") Integer serviceStatus,
            @Param("resourceScope") String resourceScope,
            @Param("size") int size,
            @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM agentcc_mcp_service WHERE is_del = 0
            <if test="keyword != null and keyword != ''">
                AND (LOWER(service_name) LIKE LOWER('%' || #{keyword} || '%')
                     OR LOWER(service_code) LIKE LOWER('%' || #{keyword} || '%'))
            </if>
            <if test="serviceType != null and serviceType != ''">
                AND service_type = #{serviceType}
            </if>
            <if test="serviceStatus != null">
                AND service_status = #{serviceStatus}
            </if>
            <if test="resourceScope != null and resourceScope != ''">
                AND resource_scope = #{resourceScope}
            </if>
            </script>
            """)
    int countMcpServices(
            @Param("keyword") String keyword,
            @Param("serviceType") String serviceType,
            @Param("serviceStatus") Integer serviceStatus,
            @Param("resourceScope") String resourceScope);

    @Select("""
            SELECT mcp_service_id, service_name, service_code, service_desc, service_type, service_status,
                   endpoint_url, auth_type, auth_config, config, sync_config,
                   connection_count, tool_count, call_count, avg_latency,
                   last_connected_at, last_error,
                   resource_scope, owner_user_id, owner_app_agent_id, owner_avatar_instance_id,
                   created_at, created_by, modified_at, modified_by
            FROM agentcc_mcp_service
            WHERE mcp_service_id = #{mcpServiceId} AND is_del = 0
            """)
    Map<String, Object> selectMcpServiceById(@Param("mcpServiceId") Long mcpServiceId);

    @Select("""
            SELECT mcp_service_id, service_name, service_code, service_type, service_status,
                   endpoint_url, resource_scope, config
            FROM agentcc_mcp_service
            WHERE mcp_service_id = #{mcpServiceId} AND is_del = 0
            """)
    Map<String, Object> selectMcpBindingTarget(@Param("mcpServiceId") Long mcpServiceId);

    @Select("""
            <script>
            SELECT * FROM agentcc_mcp_service WHERE service_code = #{serviceCode} AND is_del = 0
            <if test="excludeId != null">
                AND mcp_service_id != #{excludeId}
            </if>
            </script>
            """)
    Map<String, Object> selectMcpServiceByCode(
            @Param("serviceCode") String serviceCode,
            @Param("excludeId") Long excludeId);

    // ── Insert / Update ──

    @Insert("""
            INSERT INTO agentcc_mcp_service (
                service_name, service_code, service_desc, service_type, service_status,
                endpoint_url, auth_type, auth_config, config, sync_config,
                connection_count, tool_count, call_count, avg_latency,
                last_connected_at, last_error,
                resource_scope, owner_user_id, owner_app_agent_id, owner_avatar_instance_id,
                is_del, created_at, created_by, modified_at, modified_by
            ) VALUES (
                #{serviceName}, #{serviceCode}, #{serviceDesc}, #{serviceType}, #{serviceStatus},
                #{endpointUrl}, #{authType}, #{authConfig}, #{config}, #{syncConfig},
                0, 0, 0, 0,
                NULL, NULL,
                #{resourceScope}, #{ownerUserId}, #{ownerAppAgentId}, #{ownerAvatarInstanceId},
                0, datetime('now'), 'local-user', datetime('now'), 'local-user'
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "mcpServiceId", keyColumn = "mcp_service_id")
    int insertMcpService(McpServiceEntity mcpService);

    @Update("""
            <script>
            UPDATE agentcc_mcp_service
            SET
                service_name = #{serviceName},
                service_desc = #{serviceDesc},
                service_type = #{serviceType},
                service_status = #{serviceStatus},
                endpoint_url = #{endpointUrl},
                auth_type = #{authType},
                auth_config = #{authConfig},
                config = #{config},
                sync_config = #{syncConfig},
                resource_scope = #{resourceScope},
                modified_at = datetime('now'),
                modified_by = 'local-user'
            WHERE mcp_service_id = #{mcpServiceId} AND is_del = 0
            </script>
            """)
    int updateMcpService(McpServiceEntity mcpService);

    @Update("""
            UPDATE agentcc_mcp_service
            SET connection_count = #{connectionCount},
                tool_count = #{toolCount},
                call_count = #{callCount},
                avg_latency = #{avgLatency},
                last_connected_at = #{lastConnectedAt},
                last_error = #{lastError},
                modified_at = datetime('now'),
                modified_by = 'local-user'
            WHERE mcp_service_id = #{mcpServiceId} AND is_del = 0
            """)
    int updateMcpRuntimeState(
            @Param("mcpServiceId") Long mcpServiceId,
            @Param("connectionCount") Integer connectionCount,
            @Param("toolCount") Integer toolCount,
            @Param("callCount") Integer callCount,
            @Param("avgLatency") Double avgLatency,
            @Param("lastConnectedAt") String lastConnectedAt,
            @Param("lastError") String lastError);

    @Update("""
            UPDATE agentcc_mcp_service
            SET is_del = 1,
                service_code = substr(service_code, 1, 20) || '__deleted__' || cast(mcp_service_id as text),
                modified_at = datetime('now'),
                modified_by = 'local-user'
            WHERE mcp_service_id = #{mcpServiceId}
            """)
    int softDeleteMcpService(@Param("mcpServiceId") Long mcpServiceId);

    // ── Binding counts ──

    @Select("SELECT COUNT(*) FROM agentrt_mcp WHERE mcp_service_id = #{mcpServiceId} AND is_del = 0")
    int countAppAgentBindings(@Param("mcpServiceId") Long mcpServiceId);

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance_mcp_service WHERE mcp_service_id = #{mcpServiceId} AND is_del = 0")
    int countAvatarBindings(@Param("mcpServiceId") Long mcpServiceId);

    @Select("""
            SELECT a.app_agent_name
            FROM agentrt_mcp b
            INNER JOIN agentcc_app_agent a ON b.app_agent_id = a.app_agent_id
            WHERE b.mcp_service_id = #{mcpServiceId} AND b.is_del = 0 AND a.is_del = 0
            """)
    List<Map<String, Object>> selectBoundAppAgentNames(@Param("mcpServiceId") Long mcpServiceId);

    @Select("""
            SELECT v.avatar_instance_name
            FROM agentrt_avatar_instance_mcp_service b
            INNER JOIN agentcc_avatar_instance v ON b.avatar_instance_id = v.avatar_instance_id
            WHERE b.mcp_service_id = #{mcpServiceId} AND b.is_del = 0 AND v.is_del = 0
            """)
    List<Map<String, Object>> selectBoundAvatarNames(@Param("mcpServiceId") Long mcpServiceId);

    // ── Soft-delete all bindings for a service ──

    @Update("""
            UPDATE agentrt_mcp
            SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE mcp_service_id = #{mcpServiceId} AND is_del = 0
            """)
    int softDeleteAppAgentBindingsByServiceId(@Param("mcpServiceId") Long mcpServiceId);

    @Update("""
            UPDATE agentrt_avatar_instance_mcp_service
            SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE mcp_service_id = #{mcpServiceId} AND is_del = 0
            """)
    int softDeleteAvatarBindingsByServiceId(@Param("mcpServiceId") Long mcpServiceId);

    // ── Binding list queries ──

    @Select("""
            SELECT s.*, b.app_agent_mcp_service_id, b.app_agent_id, b.config AS bind_config, b.is_enabled
            FROM agentrt_mcp b
            INNER JOIN agentcc_mcp_service s ON b.mcp_service_id = s.mcp_service_id
            WHERE b.app_agent_id = #{appAgentId} AND b.is_del = 0 AND s.is_del = 0
            ORDER BY s.created_at DESC
            """)
    List<Map<String, Object>> selectAppAgentBindings(@Param("appAgentId") String appAgentId);

    @Select("""
            SELECT s.*, b.avatar_instance_mcp_service_id, b.avatar_instance_id, b.is_enabled, b.config AS bind_config, b.bound_at
            FROM agentrt_avatar_instance_mcp_service b
            INNER JOIN agentcc_mcp_service s ON b.mcp_service_id = s.mcp_service_id
            WHERE b.avatar_instance_id = #{avatarInstanceId} AND b.is_del = 0 AND s.is_del = 0
            ORDER BY b.bound_at DESC
            """)
    List<Map<String, Object>> selectAvatarBindings(@Param("avatarInstanceId") String avatarInstanceId);

    // ── Duplicate check ──

    @Select("SELECT COUNT(*) FROM agentrt_mcp WHERE app_agent_id = #{appAgentId} AND mcp_service_id = #{mcpServiceId} AND is_del = 0")
    int countAppAgentBinding(
            @Param("appAgentId") String appAgentId,
            @Param("mcpServiceId") Long mcpServiceId);

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance_mcp_service WHERE avatar_instance_id = #{avatarInstanceId} AND mcp_service_id = #{mcpServiceId} AND is_del = 0")
    int countAvatarBinding(
            @Param("avatarInstanceId") String avatarInstanceId,
            @Param("mcpServiceId") Long mcpServiceId);

    // ── Insert bindings ──

    @Insert("""
            INSERT INTO agentrt_mcp (
                app_agent_id, mcp_service_id, config, is_enabled,
                is_del, created_at, created_by, modified_at, modified_by
            ) VALUES (
                #{appAgentId}, #{mcpServiceId}, #{config}, 1,
                0, datetime('now'), 'local-user', datetime('now'), 'local-user'
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "appAgentMcpServiceId", keyColumn = "app_agent_mcp_service_id")
    int insertAppAgentBinding(
            @Param("appAgentId") String appAgentId,
            @Param("mcpServiceId") Long mcpServiceId,
            @Param("config") String config);

    @Insert("""
            INSERT INTO agentrt_avatar_instance_mcp_service (
                avatar_instance_id, mcp_service_id, is_enabled, config, bound_at,
                is_del, created_at, created_by, modified_at, modified_by
            ) VALUES (
                #{avatarInstanceId}, #{mcpServiceId}, #{isEnabled}, #{config}, datetime('now'),
                0, datetime('now'), 'local-user', datetime('now'), 'local-user'
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "avatarInstanceMcpServiceId", keyColumn = "avatar_instance_mcp_service_id")
    int insertAvatarBinding(
            @Param("avatarInstanceId") String avatarInstanceId,
            @Param("mcpServiceId") Long mcpServiceId,
            @Param("isEnabled") Integer isEnabled,
            @Param("config") String config);

    // ── Soft-delete single binding ──

    @Update("""
            UPDATE agentrt_mcp
            SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE app_agent_id = #{appAgentId} AND mcp_service_id = #{mcpServiceId} AND is_del = 0
            """)
    int softDeleteAppAgentBinding(
            @Param("appAgentId") String appAgentId,
            @Param("mcpServiceId") Long mcpServiceId);

    @Update("""
            UPDATE agentrt_avatar_instance_mcp_service
            SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE avatar_instance_id = #{avatarInstanceId} AND mcp_service_id = #{mcpServiceId} AND is_del = 0
            """)
    int softDeleteAvatarBinding(
            @Param("avatarInstanceId") String avatarInstanceId,
            @Param("mcpServiceId") Long mcpServiceId);

    // ── Enable / disable avatar binding ──

    @Update("""
            UPDATE agentrt_avatar_instance_mcp_service
            SET is_enabled = #{isEnabled}, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE avatar_instance_id = #{avatarInstanceId} AND mcp_service_id = #{mcpServiceId} AND is_del = 0
            """)
    int updateAvatarBindingEnabled(
            @Param("avatarInstanceId") String avatarInstanceId,
            @Param("mcpServiceId") Long mcpServiceId,
            @Param("isEnabled") Integer isEnabled);
}
