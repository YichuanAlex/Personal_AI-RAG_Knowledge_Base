package com.winning.ihs.agentic.modules.avatar;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.avatar.mapper.AvatarMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service("agenticAvatarService")
@RequiredArgsConstructor
public class AvatarService {

    /** Avatar instance status constants */
    public static final int READY = 1;
    public static final int RUNNING = 2;
    public static final int BUSY = 3;
    public static final int DISABLED = 4;
    public static final int ERROR = 5;

    private static final String DEFAULT_USER = "local-user";

    private final AvatarMapper avatarMapper;

    // ── 1. list ────────────────────────────────────────────────────────────────

    /**
     * Paginated listing with optional keyword and instanceStatus filters.
     * Passes null for scene and publishStatus (not used by this endpoint).
     */
    public PageResponse<Map<String, Object>> list(String keyword, Integer instanceStatus,
                                                   int page, int size) {
        int total = avatarMapper.countInstances(keyword, null, null, instanceStatus);
        int offset = (page - 1) * size;
        List<Map<String, Object>> content = avatarMapper.selectInstances(keyword, null, null, instanceStatus, size, offset);
        return PageResponse.of(content, total, page, size);
    }

    // ── 2. detail ──────────────────────────────────────────────────────────────

    /**
     * Full detail for one avatar instance, including bound skills/tools/mcp/a2ui and config files.
     */
    public Map<String, Object> detail(Long avatarInstanceId) {
        Map<String, Object> avatar = avatarMapper.selectInstanceById(avatarInstanceId);
        if (avatar == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Avatar instance not found");
        }

        List<Map<String, Object>> skills = avatarMapper.selectBoundSkills(avatarInstanceId);
        List<Map<String, Object>> tools = avatarMapper.selectBoundTools(avatarInstanceId);
        List<Map<String, Object>> mcp = avatarMapper.selectBoundMcp(avatarInstanceId);
        List<Map<String, Object>> a2ui = avatarMapper.selectBoundA2ui(avatarInstanceId);
        List<Map<String, Object>> configFiles = avatarMapper.selectConfigFiles(avatarInstanceId);

        Map<String, Object> enriched = new LinkedHashMap<>(avatar);
        enriched.put("skills", skills);
        enriched.put("tools", tools);
        enriched.put("mcpServices", mcp);
        enriched.put("a2uiTemplates", a2ui);
        enriched.put("configFiles", configFiles);
        return enriched;
    }

    // ── 3. create ──────────────────────────────────────────────────────────────

    /**
     * Create a new avatar instance. Checks avatarCode uniqueness before inserting.
     */
    public Map<String, Object> create(String instanceName, String avatarCode, String instanceDesc,
                                       String systemPrompt, String modelId, Integer maxTokens,
                                       Double temperature, String iconConfig, String customConfig) {
        Map<String, Object> existing = avatarMapper.selectInstanceByCode(avatarCode, null);
        if (existing != null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Avatar code already exists: " + avatarCode);
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("avatarCode", avatarCode);
        payload.put("instanceName", instanceName);
        payload.put("instanceDesc", instanceDesc);
        payload.put("iconLetter", null);
        payload.put("iconConfig", iconConfig);
        payload.put("iconUrl", null);
        payload.put("iconFileKey", null);
        payload.put("userId", DEFAULT_USER);
        payload.put("systemPrompt", systemPrompt);
        payload.put("modelId", modelId);
        payload.put("maxTokens", maxTokens != null ? maxTokens : 4096);
        payload.put("temperature", temperature != null ? temperature : 0.7);
        payload.put("instanceStatus", READY);
        payload.put("totalSessions", 0);
        payload.put("todaySessions", 0);
        payload.put("activeSessions", 0);
        payload.put("memoryCount", 0);
        payload.put("workspaceSize", 0);
        payload.put("customConfig", customConfig);
        payload.put("scheduledCleanupAt", null);
        payload.put("createdBy", DEFAULT_USER);
        payload.put("modifiedBy", DEFAULT_USER);

        avatarMapper.insertInstance(payload);

        Long insertedId = ((Number) payload.get("avatarInstanceId")).longValue();
        return avatarMapper.selectInstanceById(insertedId);
    }

    // ── 4. update ──────────────────────────────────────────────────────────────

    /**
     * Update mutable fields on an avatar instance. Validates avatarCode uniqueness if changed.
     */
    public Map<String, Object> update(Long avatarInstanceId, String instanceName, String avatarCode,
                                       String instanceDesc, String systemPrompt, String modelId,
                                       Integer maxTokens, Double temperature, String iconConfig,
                                       String customConfig) {
        Map<String, Object> existing = avatarMapper.selectInstanceById(avatarInstanceId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Avatar instance not found");
        }

        if (avatarCode != null) {
            Map<String, Object> duplicate = avatarMapper.selectInstanceByCode(avatarCode, avatarInstanceId);
            if (duplicate != null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "Avatar code already exists: " + avatarCode);
            }
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("avatarInstanceId", avatarInstanceId);
        payload.put("modifiedBy", DEFAULT_USER);

        if (avatarCode != null) payload.put("avatarCode", avatarCode);
        if (instanceName != null) payload.put("instanceName", instanceName);
        if (instanceDesc != null) payload.put("instanceDesc", instanceDesc);
        if (systemPrompt != null) payload.put("systemPrompt", systemPrompt);
        if (modelId != null) payload.put("modelId", modelId);
        if (maxTokens != null) payload.put("maxTokens", maxTokens);
        if (temperature != null) payload.put("temperature", temperature);
        if (iconConfig != null) payload.put("iconConfig", iconConfig);
        if (customConfig != null) payload.put("customConfig", customConfig);

        avatarMapper.updateInstance(payload);
        return avatarMapper.selectInstanceById(avatarInstanceId);
    }

    // ── 5. toggleStatus ────────────────────────────────────────────────────────

    /**
     * Toggle instance status: "start" → RUNNING, "stop" → DISABLED, "restart" → RUNNING.
     */
    public Map<String, Object> toggleStatus(Long avatarInstanceId, String action) {
        Map<String, Object> existing = avatarMapper.selectInstanceById(avatarInstanceId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Avatar instance not found");
        }

        int newStatus;
        switch (action) {
            case "start":
                newStatus = RUNNING;
                break;
            case "stop":
                newStatus = DISABLED;
                break;
            case "restart":
                newStatus = RUNNING;
                break;
            default:
                throw new AppException(HttpStatus.BAD_REQUEST, "Invalid action: " + action + ". Use start/stop/restart.");
        }

        avatarMapper.updateInstanceStatus(avatarInstanceId, newStatus);
        return avatarMapper.selectInstanceById(avatarInstanceId);
    }

    // ── 6. delete ──────────────────────────────────────────────────────────────

    /**
     * Delete an avatar instance. Default is soft-delete. forceDelete=true performs hard delete with cleanup.
     */
    public void delete(Long avatarInstanceId, boolean forceDelete) {
        Map<String, Object> existing = avatarMapper.selectInstanceById(avatarInstanceId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Avatar instance not found");
        }

        if (forceDelete) {
            avatarMapper.deleteBoundSkills(avatarInstanceId);
            avatarMapper.deleteBoundTools(avatarInstanceId);
            avatarMapper.deleteBoundMcp(avatarInstanceId);
            avatarMapper.deleteBoundA2ui(avatarInstanceId);
            avatarMapper.deleteConfigFiles(avatarInstanceId);
            avatarMapper.hardDeleteInstance(avatarInstanceId);
        } else {
            avatarMapper.softDeleteInstance(avatarInstanceId);
        }
    }

    // ── 7. configFiles ─────────────────────────────────────────────────────────

    /**
     * List config files for a given avatar instance.
     */
    public List<Map<String, Object>> configFiles(Long avatarInstanceId) {
        Map<String, Object> existing = avatarMapper.selectInstanceById(avatarInstanceId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Avatar instance not found");
        }
        return avatarMapper.selectConfigFiles(avatarInstanceId);
    }

    // ── 8. createConfigFile ────────────────────────────────────────────────────

    /**
     * Create a new config file for an avatar instance.
     */
    public Map<String, Object> createConfigFile(Long avatarInstanceId, String fileName, String fileContent) {
        Map<String, Object> existing = avatarMapper.selectInstanceById(avatarInstanceId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Avatar instance not found");
        }

        Map<String, Object> duplicate = avatarMapper.selectConfigFileByName(avatarInstanceId, fileName);
        if (duplicate != null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Config file already exists: " + fileName);
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("avatarInstanceId", avatarInstanceId);
        payload.put("fileName", fileName);
        payload.put("fileContent", fileContent);
        payload.put("parsedJson", null);
        payload.put("parseStatus", "pending");
        payload.put("parseErrors", null);
        payload.put("version", 1);
        payload.put("createdBy", DEFAULT_USER);
        payload.put("modifiedBy", DEFAULT_USER);

        avatarMapper.insertConfigFile(payload);

        Long insertedId = ((Number) payload.get("avatarConfigFileId")).longValue();
        return avatarMapper.selectConfigFileById(insertedId);
    }

    // ── 9. updateConfigFile ────────────────────────────────────────────────────

    /**
     * Update a config file's content and parse metadata. Creates a version snapshot before applying changes.
     */
    public Map<String, Object> updateConfigFile(Long configFileId, String fileName,
                                                  String fileContent, String parsedJson,
                                                  String parseStatus) {
        Map<String, Object> existingFile = avatarMapper.selectConfigFileById(configFileId);
        if (existingFile == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Config file not found");
        }

        // Snapshot current content as a version record before update
        int currentVersion = ((Number) existingFile.getOrDefault("version", 1)).intValue();
        Long avatarInstanceId = ((Number) existingFile.get("avatar_instance_id")).longValue();

        Map<String, Object> versionPayload = new HashMap<>();
        versionPayload.put("avatarConfigFileId", configFileId);
        versionPayload.put("avatarInstanceId", avatarInstanceId);
        versionPayload.put("fileName", existingFile.get("file_name"));
        versionPayload.put("fileContent", existingFile.get("file_content"));
        versionPayload.put("parsedJson", existingFile.get("parsed_json"));
        versionPayload.put("parseStatus", existingFile.get("parse_status"));
        versionPayload.put("parseErrors", existingFile.get("parse_errors"));
        versionPayload.put("version", currentVersion);
        versionPayload.put("changeSource", "manual");
        versionPayload.put("createdBy", DEFAULT_USER);
        avatarMapper.insertConfigFileVersion(versionPayload);

        // Apply the update
        Map<String, Object> updatePayload = new HashMap<>();
        updatePayload.put("avatarConfigFileId", configFileId);
        updatePayload.put("fileName", fileName);
        updatePayload.put("fileContent", fileContent);
        updatePayload.put("parsedJson", parsedJson);
        updatePayload.put("parseStatus", parseStatus);
        updatePayload.put("version", currentVersion + 1);
        updatePayload.put("modifiedBy", DEFAULT_USER);

        avatarMapper.updateConfigFile(updatePayload);
        return avatarMapper.selectConfigFileById(configFileId);
    }

    // ── 10. boundResources ─────────────────────────────────────────────────────

    /**
     * Return all bound resources (skills, tools, mcps, a2ui) for an avatar instance.
     */
    public Map<String, Object> boundResources(Long avatarInstanceId) {
        Map<String, Object> existing = avatarMapper.selectInstanceById(avatarInstanceId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Avatar instance not found");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("skills", avatarMapper.selectBoundSkills(avatarInstanceId));
        result.put("tools", avatarMapper.selectBoundTools(avatarInstanceId));
        result.put("mcps", avatarMapper.selectBoundMcp(avatarInstanceId));
        result.put("a2ui", avatarMapper.selectBoundA2ui(avatarInstanceId));
        return result;
    }

    // ── 11. stats ──────────────────────────────────────────────────────────────

    /**
     * Aggregate statistics: total, active, disabled, error counts.
     */
    public Map<String, Object> stats() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", avatarMapper.countAll());
        result.put("active", avatarMapper.countByStatus(RUNNING));
        result.put("ready", avatarMapper.countByStatus(READY));
        result.put("busy", avatarMapper.countByStatus(BUSY));
        result.put("disabled", avatarMapper.countByStatus(DISABLED));
        result.put("error", avatarMapper.countByStatus(ERROR));
        return result;
    }

    // ── supplementary ──────────────────────────────────────────────────────────

    /** Used by SessionService to populate session options. */
    public List<Map<String, Object>> getActiveAvatarInstances() {
        return avatarMapper.selectActiveInstances();
    }
}
