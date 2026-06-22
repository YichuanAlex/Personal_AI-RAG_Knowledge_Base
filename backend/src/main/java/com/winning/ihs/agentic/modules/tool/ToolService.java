package com.winning.ihs.agentic.modules.tool;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.tool.entity.ToolEntity;
import com.winning.ihs.agentic.modules.tool.mapper.ToolMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service("agenticToolService")
@RequiredArgsConstructor
public class ToolService {

    /** Tool status constants */
    public static final int DRAFT = 0;
    public static final int PUBLISHED = 1;
    public static final int DISABLED = 3;

    private static final String DEFAULT_USER = "local-user";

    private final ToolMapper toolMapper;

    // ── 1. list ────────────────────────────────────────────────────────────────

    /**
     * Paginated listing with optional filters.
     */
    public PageResponse<Map<String, Object>> list(String keyword, Integer toolType, Integer statusFilter,
                                                    String accessType, Boolean excludeMcp,
                                                    String resourceScope, int page, int size) {
        int total = toolMapper.countTools(keyword, toolType, statusFilter, accessType, excludeMcp, resourceScope);
        int offset = (page - 1) * size;
        List<Map<String, Object>> content = toolMapper.selectTools(keyword, toolType, statusFilter, accessType, excludeMcp, resourceScope, size, offset);
        return PageResponse.of(content, total, page, size);
    }

    // ── 2. detail ──────────────────────────────────────────────────────────────

    /**
     * Full detail for one tool, including binding counts and names.
     */
    public Map<String, Object> detail(Long toolId) {
        Map<String, Object> tool = toolMapper.selectToolById(toolId);
        if (tool == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Tool not found: " + toolId);
        }

        Map<String, Object> enriched = new LinkedHashMap<>(tool);
        enriched.put("appAgentBindingCount", toolMapper.countAppAgentBindings(toolId));
        enriched.put("avatarBindingCount", toolMapper.countAvatarBindings(toolId));
        enriched.put("boundAppAgentNames", toolMapper.selectBoundAppAgentNames(toolId));
        enriched.put("boundAvatarNames", toolMapper.selectBoundAvatarNames(toolId));
        return enriched;
    }

    // ── 3. create ──────────────────────────────────────────────────────────────

    /**
     * Create a new tool. Checks toolCode uniqueness before inserting.
     */
    public Map<String, Object> create(String toolName, String toolCode, String toolDesc,
                                       Integer toolType, Integer accessType,
                                       String iconConfig, String inputSchema, String outputSchema,
                                       String config, String resourceScope,
                                       Long ownerAppAgentId, Long ownerAvatarInstanceId) {
        Map<String, Object> existing = toolMapper.selectToolByCode(toolCode, null);
        if (existing != null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Tool code already exists: " + toolCode);
        }

        ToolEntity entity = new ToolEntity();
        entity.setToolName(toolName);
        entity.setToolCode(toolCode);
        entity.setToolDesc(toolDesc);
        entity.setToolType(toolType);
        entity.setToolStatus(DRAFT);
        entity.setAccessType(accessType);
        entity.setIconConfig(iconConfig);
        entity.setInputSchema(inputSchema);
        entity.setOutputSchema(outputSchema);
        entity.setConfig(config);
        entity.setResourceScope(resourceScope);
        entity.setOwnerUserId(DEFAULT_USER);
        entity.setOwnerAppAgentId(ownerAppAgentId);
        entity.setOwnerAvatarInstanceId(ownerAvatarInstanceId);
        entity.setVersionNo("1");

        toolMapper.insertTool(entity);
        Long generatedId = entity.getToolId() != null ? entity.getToolId().longValue() : null;
        return toolMapper.selectToolById(generatedId);
    }

    // ── 4. update ──────────────────────────────────────────────────────────────

    /**
     * Update mutable fields on a tool. Validates toolCode uniqueness if changed.
     */
    public Map<String, Object> update(Long toolId, Map<String, Object> mutation) {
        Map<String, Object> existing = toolMapper.selectToolById(toolId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Tool not found: " + toolId);
        }

        if (mutation.containsKey("toolCode")) {
            String newCode = (String) mutation.get("toolCode");
            Map<String, Object> duplicate = toolMapper.selectToolByCode(newCode, toolId);
            if (duplicate != null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "Tool code already exists: " + newCode);
            }
        }

        ToolEntity entity = mapToToolEntity(existing);
        if (mutation.containsKey("toolName")) entity.setToolName((String) mutation.get("toolName"));
        if (mutation.containsKey("toolCode")) entity.setToolCode((String) mutation.get("toolCode"));
        if (mutation.containsKey("toolDesc")) entity.setToolDesc((String) mutation.get("toolDesc"));
        if (mutation.containsKey("toolType")) entity.setToolType(toInt(mutation.get("toolType")));
        if (mutation.containsKey("accessType")) entity.setAccessType(toInt(mutation.get("accessType")));
        if (mutation.containsKey("iconConfig")) entity.setIconConfig((String) mutation.get("iconConfig"));
        if (mutation.containsKey("inputSchema")) entity.setInputSchema((String) mutation.get("inputSchema"));
        if (mutation.containsKey("outputSchema")) entity.setOutputSchema((String) mutation.get("outputSchema"));
        if (mutation.containsKey("config")) entity.setConfig((String) mutation.get("config"));
        if (mutation.containsKey("resourceScope")) entity.setResourceScope((String) mutation.get("resourceScope"));
        if (mutation.containsKey("ownerAppAgentId")) entity.setOwnerAppAgentId(toLong(mutation.get("ownerAppAgentId")));
        if (mutation.containsKey("ownerAvatarInstanceId")) entity.setOwnerAvatarInstanceId(toLong(mutation.get("ownerAvatarInstanceId")));

        toolMapper.updateTool(entity);
        return toolMapper.selectToolById(toolId);
    }

    // ── 5. delete ──────────────────────────────────────────────────────────────

    /**
     * Soft-delete a tool. If forceUnbind=true, also soft-delete all associated bindings.
     */
    public void delete(Long toolId, boolean forceUnbind) {
        Map<String, Object> existing = toolMapper.selectToolById(toolId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Tool not found: " + toolId);
        }

        toolMapper.softDeleteTool(toolId);

        if (forceUnbind) {
            toolMapper.softDeleteAppAgentBindingsByToolId(toolId);
            toolMapper.softDeleteAvatarBindingsByToolId(toolId);
        }
    }

    // ── 6. publish ──────────────────────────────────────────────────────────────

    /**
     * Publish a tool -- sets status to PUBLISHED.
     */
    public Map<String, Object> publish(Long toolId) {
        Map<String, Object> existing = toolMapper.selectToolById(toolId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Tool not found: " + toolId);
        }

        toolMapper.updateToolStatus(toolId, PUBLISHED);
        return toolMapper.selectToolById(toolId);
    }

    // ── 7. disable ──────────────────────────────────────────────────────────────

    /**
     * Disable a tool -- sets status to DISABLED.
     */
    public Map<String, Object> disable(Long toolId) {
        Map<String, Object> existing = toolMapper.selectToolById(toolId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Tool not found: " + toolId);
        }

        toolMapper.updateToolStatus(toolId, DISABLED);
        return toolMapper.selectToolById(toolId);
    }

    // ── 8. appAgentBindings ────────────────────────────────────────────────────

    /**
     * List all tools bound to a specific app agent.
     */
    public List<Map<String, Object>> appAgentBindings(Long appAgentId) {
        return toolMapper.selectAppAgentTools(appAgentId);
    }

    // ── 9. avatarBindings ──────────────────────────────────────────────────────

    /**
     * List all tools bound to a specific avatar instance.
     */
    public List<Map<String, Object>> avatarBindings(Long avatarInstanceId) {
        return toolMapper.selectAvatarInstanceTools(avatarInstanceId);
    }

    // ── 10. bindToAppAgent ──────────────────────────────────────────────────────

    /**
     * Bind a tool to an app agent. Checks for duplicate binding before inserting.
     */
    public Map<String, Object> bindToAppAgent(Long appAgentId, Long toolId, Integer priority,
                                                Integer isRequired, String config) {
        Map<String, Object> tool = toolMapper.selectToolById(toolId);
        if (tool == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Tool not found: " + toolId);
        }

        int existing = toolMapper.countAppAgentToolBinding(appAgentId, toolId);
        if (existing > 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Tool already bound to this app agent");
        }

        toolMapper.insertAppAgentBinding(appAgentId, toolId,
                priority != null ? priority : 0,
                isRequired != null ? isRequired : 0,
                config);
        return toolMapper.selectToolById(toolId);
    }

    // ── 11. bindToAvatar ────────────────────────────────────────────────────────

    /**
     * Bind a tool to an avatar instance. Checks for duplicate binding before inserting.
     */
    public Map<String, Object> bindToAvatar(Long avatarInstanceId, Long toolId,
                                              Integer isEnabled, String config) {
        Map<String, Object> tool = toolMapper.selectToolById(toolId);
        if (tool == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Tool not found: " + toolId);
        }

        int existing = toolMapper.countAvatarToolBinding(avatarInstanceId, toolId);
        if (existing > 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Tool already bound to this avatar instance");
        }

        toolMapper.insertAvatarBinding(avatarInstanceId, toolId,
                isEnabled != null ? isEnabled : 1, config);
        return toolMapper.selectToolById(toolId);
    }

    // ── 12. unbindFromAppAgent ──────────────────────────────────────────────────

    /**
     * Unbind a tool from an app agent -- soft-delete the binding row.
     */
    public void unbindFromAppAgent(Long appAgentId, Long toolId) {
        toolMapper.softDeleteAppAgentBinding(appAgentId, toolId);
    }

    // ── 13. unbindFromAvatar ────────────────────────────────────────────────────

    /**
     * Unbind a tool from an avatar instance -- soft-delete the binding row.
     */
    public void unbindFromAvatar(Long avatarInstanceId, Long toolId) {
        toolMapper.softDeleteAvatarBinding(avatarInstanceId, toolId);
    }

    // ── 14. toggleAvatarBinding ─────────────────────────────────────────────────

    /**
     * Toggle the is_enabled flag on an avatar-tool binding.
     */
    public void toggleAvatarBinding(Long avatarInstanceId, Long toolId, Integer isEnabled) {
        toolMapper.updateAvatarBindingEnabled(avatarInstanceId, toolId, isEnabled);
    }

    // ── helper ──────────────────────────────────────────────────────────────────

    private ToolEntity mapToToolEntity(Map<String, Object> map) {
        ToolEntity e = new ToolEntity();
        e.setToolId(toLong(map.get("tool_id")));
        e.setToolName((String) map.get("tool_name"));
        e.setToolCode((String) map.get("tool_code"));
        e.setToolDesc((String) map.get("tool_desc"));
        e.setToolType(toInt(map.get("tool_type")));
        e.setToolStatus(toInt(map.get("tool_status")));
        e.setAccessType(toInt(map.get("access_type")));
        e.setIconConfig((String) map.get("icon_config"));
        e.setInputSchema((String) map.get("input_schema"));
        e.setOutputSchema((String) map.get("output_schema"));
        e.setConfig((String) map.get("config"));
        e.setResourceScope((String) map.get("resource_scope"));
        e.setOwnerUserId((String) map.get("owner_user_id"));
        e.setOwnerAppAgentId(toLong(map.get("owner_app_agent_id")));
        e.setOwnerAvatarInstanceId(toLong(map.get("owner_avatar_instance_id")));
        e.setCallCount(toInt(map.get("call_count")));
        e.setAvgLatency(toInt(map.get("avg_latency")));
        e.setVersionNo((String) map.get("version_no"));
        return e;
    }

    private static Long toLong(Object val) {
        if (val == null) return null;
        if (val instanceof Number) return ((Number) val).longValue();
        return Long.parseLong(val.toString());
    }

    private static Integer toInt(Object val) {
        if (val == null) return null;
        if (val instanceof Number) return ((Number) val).intValue();
        return Integer.parseInt(val.toString());
    }
}
