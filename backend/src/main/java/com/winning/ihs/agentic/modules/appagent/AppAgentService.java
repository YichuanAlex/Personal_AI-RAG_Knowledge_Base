package com.winning.ihs.agentic.modules.appagent;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.appagent.mapper.AppAgentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service("agenticAppAgentService")
@RequiredArgsConstructor
public class AppAgentService {

    private static final ObjectMapper OM = new ObjectMapper();
    private static final DateTimeFormatter SQLITE_DT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String LOCAL_USER = "local-user";

    // ── Agent status constants ──
    public static final int DRAFT    = 0;
    public static final int PUBLISHED = 1;
    public static final int OFFLINE  = 3;

    // ── Version status constants ──
    public static final int VERSION_HISTORY = 0;
    public static final int VERSION_CURRENT = 1;

    private final AppAgentMapper mapper;

    // ── Helpers ───────────────────────────────────────────────────────────

    /** Null-safe key lookup with camelCase / snake_case fallback. */
    private Object value(Map<String, Object> map, String key) {
        if (map == null) return null;
        Object v = map.get(key);
        if (v != null) return v;
        String snake = key.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase();
        return map.get(snake);
    }

    private int intVal(Map<String, Object> map, String key) {
        Object v = value(map, key);
        if (v == null) return 0;
        return ((Number) v).intValue();
    }

    private long longVal(Map<String, Object> map, String key) {
        Object v = value(map, key);
        if (v == null) return 0L;
        return ((Number) v).longValue();
    }

    private String now() {
        return LocalDateTime.now().format(SQLITE_DT);
    }

    /** Parse JSON string into Map; returns empty map on failure. */
    private Map<String, Object> parseJsonMap(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return OM.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    /** Serialize Map to JSON string; returns null on empty/failure. */
    private String toJsonString(Map<String, Object> map) {
        if (map == null || map.isEmpty()) return null;
        try {
            return OM.writeValueAsString(map);
        } catch (Exception e) {
            return null;
        }
    }

    // ── 1. List ───────────────────────────────────────────────────────────

    public PageResponse<Map<String, Object>> list(
            String keyword, Integer status, String boundSystem, int page, int size) {
        int offset = (page - 1) * size;
        List<Map<String, Object>> agents =
                mapper.selectAgents(keyword, status, boundSystem, size, offset);
        int total = mapper.countAgents(keyword, status, boundSystem);
        return PageResponse.of(agents, total, page, size);
    }

    // ── 2. Detail ─────────────────────────────────────────────────────────

    public Map<String, Object> detail(Long appAgentId) {
        Map<String, Object> agent = mapper.selectAgentById(appAgentId);
        if (agent == null) {
            throw new AppException(HttpStatus.NOT_FOUND,
                    "Agent not found: " + appAgentId);
        }

        List<Map<String, Object>> skills = mapper.selectBoundSkills(appAgentId);
        List<Map<String, Object>> tools  = mapper.selectBoundTools(appAgentId);
        List<Map<String, Object>> mcps   = mapper.selectBoundMcp(appAgentId);
        List<Map<String, Object>> a2ui   = mapper.selectBoundA2ui(appAgentId);

        Map<String, Object> result = new LinkedHashMap<>(agent);
        result.put("skillCount", skills.size());
        result.put("toolCount",  tools.size());
        result.put("mcpCount",   mcps.size());
        result.put("a2uiCount",  a2ui.size());
        result.put("boundSkills", skills);
        result.put("boundTools",  tools);
        result.put("boundMcp",    mcps);
        result.put("boundA2ui",   a2ui);
        return result;
    }

    // ── 3. Create ─────────────────────────────────────────────────────────

    public Map<String, Object> create(
            String agentName, String agentCode, String agentDesc, Integer agentType,
            String promptTemplate, String welcomeMessage,
            String boundSystemCode, String boundSystemName, String boundSystemVersion,
            String iconConfig, String config, String runMode) {

        // Uniqueness check
        Map<String, Object> existing = mapper.selectAgentByCode(agentCode, null);
        if (existing != null) {
            throw new AppException(HttpStatus.BAD_REQUEST,
                    "Agent code already exists: " + agentCode);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("appAgentId", null); // AUTOINCREMENT placeholder
        payload.put("agentName", agentName);
        payload.put("agentCode", agentCode);
        payload.put("agentDesc", agentDesc);
        payload.put("agentType", agentType != null ? agentType : 0);
        payload.put("agentStatus", DRAFT);
        payload.put("boundSystemCode", boundSystemCode);
        payload.put("boundSystemName", boundSystemName);
        payload.put("boundSystemVersion", boundSystemVersion);
        payload.put("iconConfig", iconConfig);
        payload.put("config", config);
        payload.put("promptTemplate", promptTemplate);
        payload.put("welcomeMessage", welcomeMessage);
        payload.put("runMode", runMode != null ? runMode : "manual");
        payload.put("createdBy", LOCAL_USER);
        payload.put("modifiedBy", LOCAL_USER);

        mapper.insertAgent(payload);
        Long generatedId = ((Number) payload.get("appAgentId")).longValue();
        return mapper.selectAgentById(generatedId);
    }

    // ── 4. Update ─────────────────────────────────────────────────────────

    public Map<String, Object> update(Long appAgentId, Map<String, Object> fields) {
        Map<String, Object> agent = mapper.selectAgentById(appAgentId);
        if (agent == null) {
            throw new AppException(HttpStatus.NOT_FOUND,
                    "Agent not found: " + appAgentId);
        }

        // Code uniqueness check if agentCode is being changed
        Object newCode = value(fields, "agentCode");
        if (newCode != null) {
            Map<String, Object> conflict =
                    mapper.selectAgentByCode((String) newCode, appAgentId);
            if (conflict != null) {
                throw new AppException(HttpStatus.BAD_REQUEST,
                        "Agent code already exists: " + newCode);
            }
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("appAgentId", appAgentId);
        payload.put("modifiedBy", LOCAL_USER);

        String[] updatable = {
                "agentName", "agentCode", "agentDesc", "agentType",
                "promptTemplate", "welcomeMessage", "config", "iconConfig",
                "boundSystemCode", "boundSystemName", "boundSystemVersion", "runMode"
        };
        for (String key : updatable) {
            Object v = value(fields, key);
            if (v != null) {
                payload.put(key, v);
            }
        }

        mapper.updateAgent(payload);
        return mapper.selectAgentById(appAgentId);
    }

    // ── 5. Delete ─────────────────────────────────────────────────────────

    public void delete(Long appAgentId) {
        Map<String, Object> agent = mapper.selectAgentById(appAgentId);
        if (agent == null) {
            throw new AppException(HttpStatus.NOT_FOUND,
                    "Agent not found: " + appAgentId);
        }

        // Soft-delete agent (mapper appends suffix to agent_code to free the code)
        mapper.softDeleteAgent(appAgentId);
        // Soft-delete all bound resources
        mapper.softDeleteSkillBindings(appAgentId);
        mapper.softDeleteToolBindings(appAgentId);
        mapper.softDeleteMcpBindings(appAgentId);
        mapper.softDeleteA2uiBindings(appAgentId);
    }

    // ── 6. Publish ────────────────────────────────────────────────────────

    public Map<String, Object> publish(
            Long appAgentId, String versionNo, String versionDesc, String releaseNote) {
        Map<String, Object> agent = mapper.selectAgentById(appAgentId);
        if (agent == null) {
            throw new AppException(HttpStatus.NOT_FOUND,
                    "Agent not found: " + appAgentId);
        }

        int currentStatus = intVal(agent, "agentStatus");
        if (currentStatus != DRAFT && currentStatus != OFFLINE) {
            throw new AppException(HttpStatus.BAD_REQUEST,
                    "Agent must be DRAFT or OFFLINE to publish, current: " + currentStatus);
        }

        // ── Build snapshot config ──
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("agentName",          value(agent, "agentName"));
        snapshot.put("agentDesc",          value(agent, "agentDesc"));
        snapshot.put("agentType",          value(agent, "agentType"));
        snapshot.put("promptTemplate",     value(agent, "promptTemplate"));
        snapshot.put("welcomeMessage",     value(agent, "welcomeMessage"));
        snapshot.put("config",             parseJsonMap((String) value(agent, "config")));
        snapshot.put("iconConfig",         parseJsonMap((String) value(agent, "iconConfig")));
        snapshot.put("boundSystemCode",    value(agent, "boundSystemCode"));
        snapshot.put("boundSystemName",    value(agent, "boundSystemName"));
        snapshot.put("boundSystemVersion", value(agent, "boundSystemVersion"));
        snapshot.put("runMode",            value(agent, "runMode"));
        // Include bound resource IDs
        snapshot.put("boundSkillIds", mapper.selectBoundSkills(appAgentId).stream()
                .map(b -> longVal(b, "skillId")).toList());
        snapshot.put("boundToolIds", mapper.selectBoundTools(appAgentId).stream()
                .map(b -> longVal(b, "toolId")).toList());
        snapshot.put("boundMcpIds", mapper.selectBoundMcp(appAgentId).stream()
                .map(b -> longVal(b, "mcpServiceId")).toList());
        snapshot.put("boundA2uiIds", mapper.selectBoundA2ui(appAgentId).stream()
                .map(b -> longVal(b, "templateId")).toList());

        // Resolve previous version
        Object prevVersionId = value(agent, "currentVersionId");

        // Auto-generate versionNo if not provided
        if (versionNo == null || versionNo.isBlank()) {
            int versionCount = mapper.countVersions(appAgentId);
            versionNo = "v" + (versionCount + 1);
        }

        // Step 1: demote existing current version(s) to HISTORY
        mapper.demoteVersion(appAgentId);

        // Step 2: insert new CURRENT version
        String publishedAt = now();
        Map<String, Object> versionPayload = new LinkedHashMap<>();
        versionPayload.put("versionId",      null); // AUTOINCREMENT placeholder
        versionPayload.put("appAgentId",     appAgentId);
        versionPayload.put("versionNo",      versionNo);
        versionPayload.put("versionDesc",    versionDesc);
        versionPayload.put("snapshotConfig", toJsonString(snapshot));
        versionPayload.put("prevVersionId",  prevVersionId);
        versionPayload.put("releaseNote",    releaseNote);
        versionPayload.put("status",         VERSION_CURRENT);
        versionPayload.put("publishedAt",    publishedAt);
        versionPayload.put("publishedBy",    LOCAL_USER);
        versionPayload.put("createdBy",      LOCAL_USER);
        versionPayload.put("modifiedBy",     LOCAL_USER);

        mapper.insertVersion(versionPayload);
        Long newVersionId = ((Number) versionPayload.get("versionId")).longValue();

        // Step 3: update agent — set current_version_id + PUBLISHED status
        mapper.updateCurrentVersion(appAgentId, newVersionId, PUBLISHED);

        // Return publish result
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("appAgentId",  appAgentId);
        result.put("versionId",   newVersionId);
        result.put("versionNo",   versionNo);
        result.put("agentStatus", PUBLISHED);
        result.put("publishedAt", publishedAt);
        return result;
    }

    // ── 7. Offline ────────────────────────────────────────────────────────

    public Map<String, Object> offline(Long appAgentId) {
        Map<String, Object> agent = mapper.selectAgentById(appAgentId);
        if (agent == null) {
            throw new AppException(HttpStatus.NOT_FOUND,
                    "Agent not found: " + appAgentId);
        }

        int currentStatus = intVal(agent, "agentStatus");
        if (currentStatus != PUBLISHED) {
            throw new AppException(HttpStatus.BAD_REQUEST,
                    "Agent must be PUBLISHED to offline, current: " + currentStatus);
        }

        // Demote current version to HISTORY
        mapper.demoteVersion(appAgentId);

        // Update agent: clear current_version_id, set OFFLINE status
        mapper.updateCurrentVersion(appAgentId, null, OFFLINE);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("appAgentId",  appAgentId);
        result.put("agentStatus", OFFLINE);
        return result;
    }

    // ── 8. Bound Resources ────────────────────────────────────────────────

    public Map<String, Object> boundResources(Long appAgentId) {
        Map<String, Object> agent = mapper.selectAgentById(appAgentId);
        if (agent == null) {
            throw new AppException(HttpStatus.NOT_FOUND,
                    "Agent not found: " + appAgentId);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("skills", mapper.selectBoundSkills(appAgentId));
        result.put("tools",  mapper.selectBoundTools(appAgentId));
        result.put("mcps",   mapper.selectBoundMcp(appAgentId));
        result.put("a2ui",   mapper.selectBoundA2ui(appAgentId));
        return result;
    }
}
