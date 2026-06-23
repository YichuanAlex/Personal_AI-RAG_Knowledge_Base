package com.winning.ihs.agentic.modules.mcp.service;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.mcp.entity.McpServiceEntity;
import com.winning.ihs.agentic.modules.mcp.mapper.McpMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service("agenticMcpManagementService")
@RequiredArgsConstructor
public class McpManagementService {

    private static final String DEFAULT_USER = "local-user";
    private static final int DRAFT = 0;
    private static final int PUBLISHED = 1;
    private static final int DISABLED = 3;

    private final McpMapper mcpMapper;

    // ── CRUD ──

    public PageResponse<Map<String, Object>> list(String keyword, String serviceType,
                                                    Integer serviceStatus, String resourceScope,
                                                    int page, int size) {
        int total = mcpMapper.countMcpServices(keyword, serviceType, serviceStatus, resourceScope);
        int offset = (page - 1) * size;
        List<Map<String, Object>> content = mcpMapper.selectMcpServices(keyword, serviceType, serviceStatus, resourceScope, size, offset);
        return PageResponse.of(content, total, page, size);
    }

    public Map<String, Object> getById(Long mcpServiceId) {
        Map<String, Object> result = mcpMapper.selectMcpServiceById(mcpServiceId);
        if (result == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "MCP service not found: " + mcpServiceId);
        }
        return result;
    }

    public Map<String, Object> create(String serviceName, String serviceCode, String serviceDesc,
                                       Integer serviceType, String endpointUrl, Integer authType,
                                       String authConfig, String config, String syncConfig,
                                       String resourceScope, Long ownerAppAgentId,
                                       Long ownerAvatarInstanceId) {
        Map<String, Object> existing = mcpMapper.selectMcpServiceByCode(serviceCode, null);
        if (existing != null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Service code already exists: " + serviceCode);
        }

        McpServiceEntity entity = new McpServiceEntity();
        entity.setServiceName(serviceName);
        entity.setServiceCode(serviceCode);
        entity.setServiceDesc(serviceDesc);
        entity.setServiceType(serviceType);
        entity.setServiceStatus(DRAFT);
        entity.setEndpointUrl(endpointUrl);
        entity.setAuthType(authType);
        entity.setAuthConfig(authConfig);
        entity.setConfig(config);
        entity.setSyncConfig(syncConfig);
        entity.setResourceScope(resourceScope != null ? resourceScope : "PUBLIC");
        entity.setOwnerUserId(DEFAULT_USER);
        entity.setOwnerAppAgentId(ownerAppAgentId);
        entity.setOwnerAvatarInstanceId(ownerAvatarInstanceId);
        entity.setConnectionCount(0);
        entity.setToolCount(0);
        entity.setCallCount(0);
        entity.setAvgLatency(0);
        entity.setCreatedBy(DEFAULT_USER);
        entity.setModifiedBy(DEFAULT_USER);

        mcpMapper.insertMcpService(entity);
        Long generatedId = entity.getMcpServiceId() != null ? entity.getMcpServiceId().longValue() : null;
        return getById(generatedId);
    }

    public Map<String, Object> update(Long mcpServiceId, Map<String, Object> mutations) {
        Map<String, Object> existing = mcpMapper.selectMcpServiceById(mcpServiceId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "MCP service not found: " + mcpServiceId);
        }

        if (mutations.containsKey("serviceCode")) {
            String newCode = (String) mutations.get("serviceCode");
            Map<String, Object> duplicate = mcpMapper.selectMcpServiceByCode(newCode, mcpServiceId);
            if (duplicate != null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "Service code already exists: " + newCode);
            }
        }

        McpServiceEntity entity = new McpServiceEntity();
        entity.setMcpServiceId(mcpServiceId);
        entity.setServiceName(mutations.containsKey("serviceName") ? (String) mutations.get("serviceName") : (String) existing.get("service_name"));
        entity.setServiceCode(mutations.containsKey("serviceCode") ? (String) mutations.get("serviceCode") : (String) existing.get("service_code"));
        entity.setServiceDesc(mutations.containsKey("serviceDesc") ? (String) mutations.get("serviceDesc") : (String) existing.get("service_desc"));
        entity.setServiceType(mutations.containsKey("serviceType") ? toIntegerObj(mutations.get("serviceType")) : toIntegerObj(existing.get("service_type")));
        entity.setServiceStatus(toInteger(existing.get("service_status")));
        entity.setEndpointUrl(mutations.containsKey("endpointUrl") ? (String) mutations.get("endpointUrl") : (String) existing.get("endpoint_url"));
        entity.setAuthType(mutations.containsKey("authType") ? toIntegerObj(mutations.get("authType")) : toIntegerObj(existing.get("auth_type")));
        entity.setAuthConfig(mutations.containsKey("authConfig") ? (String) mutations.get("authConfig") : (String) existing.get("auth_config"));
        entity.setConfig(mutations.containsKey("config") ? (String) mutations.get("config") : (String) existing.get("config"));
        entity.setSyncConfig(mutations.containsKey("syncConfig") ? (String) mutations.get("syncConfig") : (String) existing.get("sync_config"));
        entity.setResourceScope(mutations.containsKey("resourceScope") ? (String) mutations.get("resourceScope") : (String) existing.get("resource_scope"));
        entity.setOwnerAppAgentId(mutations.containsKey("ownerAppAgentId") ? toLongObj(mutations.get("ownerAppAgentId")) : toLongObj(existing.get("owner_app_agent_id")));
        entity.setOwnerAvatarInstanceId(mutations.containsKey("ownerAvatarInstanceId") ? toLongObj(mutations.get("ownerAvatarInstanceId")) : toLongObj(existing.get("owner_avatar_instance_id")));

        mcpMapper.updateMcpService(entity);
        return getById(mcpServiceId);
    }

    public void delete(Long mcpServiceId, boolean forceUnbind) {
        Map<String, Object> existing = mcpMapper.selectMcpServiceById(mcpServiceId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "MCP service not found: " + mcpServiceId);
        }

        int agentBindings = mcpMapper.countAppAgentBindings(mcpServiceId);
        int avatarBindings = mcpMapper.countAvatarBindings(mcpServiceId);
        int totalBindings = agentBindings + avatarBindings;

        if (totalBindings > 0 && !forceUnbind) {
            throw new AppException(HttpStatus.BAD_REQUEST,
                    "MCP service has " + totalBindings + " active bindings. Set forceUnbind=true to remove them.");
        }

        if (forceUnbind) {
            mcpMapper.softDeleteAppAgentBindingsByServiceId(mcpServiceId);
            mcpMapper.softDeleteAvatarBindingsByServiceId(mcpServiceId);
        }

        mcpMapper.softDeleteMcpService(mcpServiceId);
    }

    public Map<String, Object> publish(Long mcpServiceId) {
        Map<String, Object> existing = getById(mcpServiceId);
        int currentStatus = toInteger(existing.get("service_status"));
        if (currentStatus != DRAFT) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only DRAFT services can be published");
        }

        McpServiceEntity entity = new McpServiceEntity();
        entity.setMcpServiceId(mcpServiceId);
        entity.setServiceName((String) existing.get("service_name"));
        entity.setServiceCode((String) existing.get("service_code"));
        entity.setServiceDesc((String) existing.get("service_desc"));
        entity.setServiceType(existing.get("service_type") != null ? ((Number) existing.get("service_type")).intValue() : null);
        entity.setServiceStatus(PUBLISHED);
        entity.setEndpointUrl((String) existing.get("endpoint_url"));
        entity.setAuthType(existing.get("auth_type") != null ? ((Number) existing.get("auth_type")).intValue() : null);
        entity.setAuthConfig((String) existing.get("auth_config"));
        entity.setConfig((String) existing.get("config"));
        entity.setSyncConfig((String) existing.get("sync_config"));
        entity.setResourceScope((String) existing.get("resource_scope"));
        entity.setOwnerUserId((String) existing.get("owner_user_id"));
        entity.setOwnerAppAgentId(existing.get("owner_app_agent_id") != null ? ((Number) existing.get("owner_app_agent_id")).longValue() : null);
        entity.setOwnerAvatarInstanceId(existing.get("owner_avatar_instance_id") != null ? ((Number) existing.get("owner_avatar_instance_id")).longValue() : null);

        mcpMapper.updateMcpService(entity);
        return getById(mcpServiceId);
    }

    public Map<String, Object> disable(Long mcpServiceId) {
        Map<String, Object> existing = getById(mcpServiceId);
        int currentStatus = toInteger(existing.get("service_status"));
        if (currentStatus != PUBLISHED) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only PUBLISHED services can be disabled");
        }

        McpServiceEntity entity = new McpServiceEntity();
        entity.setMcpServiceId(mcpServiceId);
        entity.setServiceName((String) existing.get("service_name"));
        entity.setServiceCode((String) existing.get("service_code"));
        entity.setServiceDesc((String) existing.get("service_desc"));
        entity.setServiceType(existing.get("service_type") != null ? ((Number) existing.get("service_type")).intValue() : null);
        entity.setServiceStatus(DISABLED);
        entity.setEndpointUrl((String) existing.get("endpoint_url"));
        entity.setAuthType(existing.get("auth_type") != null ? ((Number) existing.get("auth_type")).intValue() : null);
        entity.setAuthConfig((String) existing.get("auth_config"));
        entity.setConfig((String) existing.get("config"));
        entity.setSyncConfig((String) existing.get("sync_config"));
        entity.setResourceScope((String) existing.get("resource_scope"));
        entity.setOwnerUserId((String) existing.get("owner_user_id"));
        entity.setOwnerAppAgentId(existing.get("owner_app_agent_id") != null ? ((Number) existing.get("owner_app_agent_id")).longValue() : null);
        entity.setOwnerAvatarInstanceId(existing.get("owner_avatar_instance_id") != null ? ((Number) existing.get("owner_avatar_instance_id")).longValue() : null);

        mcpMapper.updateMcpService(entity);
        return getById(mcpServiceId);
    }

    // ── Runtime operations (stub) ──

    public Map<String, Object> connect(Long mcpServiceId) {
        getById(mcpServiceId);
        mcpMapper.updateMcpRuntimeState(mcpServiceId, 1, null, null, null, null, null);
        return Map.of("status", "connected", "message", "Connect stub - not implemented yet", "mcpServiceId", mcpServiceId);
    }

    public Map<String, Object> disconnect(Long mcpServiceId) {
        Map<String, Object> existing = getById(mcpServiceId);
        String lastConnectedAt = (String) existing.get("last_connected_at");
        mcpMapper.updateMcpRuntimeState(mcpServiceId, 0, null, null, null, lastConnectedAt, null);
        return Map.of("status", "disconnected", "message", "Disconnect stub", "mcpServiceId", mcpServiceId);
    }

    public Map<String, Object> restart(Long mcpServiceId) {
        disconnect(mcpServiceId);
        return connect(mcpServiceId);
    }

    public Map<String, Object> syncTools(Long mcpServiceId) {
        getById(mcpServiceId);
        return Map.of("status", "synced", "toolCount", 0, "message", "Sync tools stub", "mcpServiceId", mcpServiceId);
    }

    // ── Binding operations ──

    public List<Map<String, Object>> listAppAgentBindings(String appAgentId) {
        return mcpMapper.selectAppAgentBindings(appAgentId);
    }

    public List<Map<String, Object>> listAvatarBindings(String avatarInstanceId) {
        return mcpMapper.selectAvatarBindings(avatarInstanceId);
    }

    public Map<String, Object> bindToAppAgent(String appAgentId, Long mcpServiceId, String config) {
        Map<String, Object> service = getById(mcpServiceId);
        int status = toInteger(service.get("service_status"));
        if (status != PUBLISHED) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only PUBLISHED MCP services can be bound to an agent.");
        }

        int count = mcpMapper.countAppAgentBinding(appAgentId, mcpServiceId);
        if (count > 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Agent is already bound to this MCP service.");
        }

        mcpMapper.insertAppAgentBinding(appAgentId, mcpServiceId, config);
        return mcpMapper.selectMcpBindingTarget(mcpServiceId);
    }

    public Map<String, Object> bindToAvatar(String avatarInstanceId, Long mcpServiceId, Integer isEnabled, String config) {
        Map<String, Object> service = getById(mcpServiceId);
        int status = toInteger(service.get("service_status"));
        if (status != PUBLISHED) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only PUBLISHED MCP services can be bound to an avatar instance.");
        }

        int count = mcpMapper.countAvatarBinding(avatarInstanceId, mcpServiceId);
        if (count > 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Avatar instance is already bound to this MCP service.");
        }

        mcpMapper.insertAvatarBinding(avatarInstanceId, mcpServiceId,
                isEnabled != null ? isEnabled : 1, config);
        return mcpMapper.selectMcpBindingTarget(mcpServiceId);
    }

    public void unbindFromAppAgent(String appAgentId, Long mcpServiceId) {
        mcpMapper.softDeleteAppAgentBinding(appAgentId, mcpServiceId);
    }

    public void unbindFromAvatar(String avatarInstanceId, Long mcpServiceId) {
        mcpMapper.softDeleteAvatarBinding(avatarInstanceId, mcpServiceId);
    }

    public void toggleAvatarBinding(String avatarInstanceId, Long mcpServiceId, Integer isEnabled) {
        mcpMapper.updateAvatarBindingEnabled(avatarInstanceId, mcpServiceId, isEnabled);
    }

    // ── Helper ──

    private int toInteger(Object value) {
        if (value == null) return 0;
        if (value instanceof Number) return ((Number) value).intValue();
        return 0;
    }

    private Integer toIntegerObj(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).intValue();
        return Integer.parseInt(value.toString());
    }

    private Long toLongObj(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).longValue();
        return Long.parseLong(value.toString());
    }
}
