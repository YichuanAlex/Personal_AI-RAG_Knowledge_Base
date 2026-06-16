package com.winning.ihs.agentrt.core.memory.tool;

import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.tools.mem.MemoryToolSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.*;

public class MemoryTools {
    private static final Logger log = LoggerFactory.getLogger(MemoryTools.class);

    private MemoryService svc() { return MemoryService.INSTANCE; }

    @Tool(name = "memory_write", description = "写入一条记忆到长期记忆库。当用户要求「记住」「记录」「以后都…」或主动透露个人信息、项目信息时使用此工具。\n"
        + "【重要】同一句话可能包含多种类型信息，应拆成多次调用分别写入。例如「我是医生助理，回复要幽默活泼」→ 调用两次：IDENTITY(医生助理) + PREFERENCE(幽默活泼风格)。")
    public Map<String, Object> memoryWrite(
            @ToolParam(description = "记忆类型，根据内容选择：\n"
                + "- IDENTITY: 用户身份信息（姓名、职业、角色），例：「我是Java工程师」\n"
                + "- PREFERENCE: 用户喜恶偏好（喜欢/不喜欢什么），例：「我喜欢简洁的代码风格」\n"
                + "- PRACTICE: 用户一贯做法和习惯（跨项目通用的工作方式），例：「我习惯先写测试」「我总是小步提交」\n"
                + "- PROJECT_PORTRAIT: 项目定稿信息（技术栈、架构、流程），需同时指定 chapter\n"
                + "- PROJECT_JOURNAL: 项目流水（今天发生了什么、做了什么决策）\n"
                + "- PROJECT_LESSON: 项目教训（踩坑+原因+修正），例：「连接池没配导致超时，加了pool.maxSize解决」") String type,
            @ToolParam(description = "记忆内容，≤300字（PROJECT_PORTRAIT 除外）") String content,
            @ToolParam(description = "仅 PROJECT_PORTRAIT 时必填: 概况与架构, 技术栈与决策, 协作与流程, 进展与里程碑", required = false) String chapter) {
        if (!MemoryToolSupport.isEnabled()) return Map.of("code", 503, "message", "Memory disabled");
        log.info("=== Tool call: memory_write === type={}, chapter={}", type, chapter);
        try {
            MemoryType memType = MemoryType.fromString(type);
            if (memType == null) return Map.of("code", 400, "message", "Invalid type: " + type);
            if (memType == MemoryType.PROJECT_PORTRAIT && (chapter == null || chapter.isBlank())) {
                return Map.of("code", 400, "message", "chapter is required for PROJECT_PORTRAIT");
            }
            String userId = currentUserId();
            String scope = currentScope();
            Memory result = svc().write(userId, scope, memType, content, chapter);
            if (result == null) return Map.of("code", 409, "message", "Write blocked");
            return Map.of("code", 200, "success", true, "memoryId", result.getId());
        } catch (Exception e) {
            log.error("memory_write error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed: " + e.getMessage());
        }
    }

    @Tool(name = "memory_search", description = "搜索记忆库，返回相关记忆条目。")
    public Map<String, Object> memorySearch(
            @ToolParam(description = "搜索查询") String query,
            @ToolParam(description = "可选，限定搜索类型列表", required = false) List<String> types,
            @ToolParam(description = "是否包含已归档记忆", required = false) Boolean includeArchived,
            @ToolParam(description = "返回条数上限", required = false) Integer limit) {
        if (!MemoryToolSupport.isEnabled()) return Map.of("code", 503, "message", "Memory disabled");
        log.info("=== Tool call: memory_search === query={}", query);
        try {
            List<MemoryType> typeList = null;
            if (types != null && !types.isEmpty()) {
                typeList = types.stream().map(MemoryType::fromString).filter(Objects::nonNull).toList();
            }
            String userId = currentUserId();
            String scope = currentScope();
            List<Memory> results = svc().search(userId, scope, query, typeList,
                includeArchived != null && includeArchived, limit != null ? limit : 10);
            List<Map<String, Object>> items = results.stream().map(m -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", m.getId());
                item.put("type", m.getMemoryType());
                item.put("content", m.getContent());
                item.put("confidence", m.getConfidence());
                item.put("created_at", m.getCreatedAt());
                return item;
            }).toList();
            return Map.of("code", 200, "results", items, "total", items.size());
        } catch (Exception e) {
            log.error("memory_search error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed: " + e.getMessage());
        }
    }

    @Tool(name = "session_search", description = "搜索历史会话中的聊天消息原文。")
    public Map<String, Object> sessionSearch(
            @ToolParam(description = "搜索关键词或语义查询") String query,
            @ToolParam(description = "可选，限定搜索指定 session", required = false) String sessionId,
            @ToolParam(description = "返回条数上限", required = false) Integer limit) {
        if (!MemoryToolSupport.isEnabled()) return Map.of("code", 503, "message", "Memory disabled");
        log.info("=== Tool call: session_search === query={}", query);
        try {
            String userId = currentUserId();
            List<Map<String, Object>> results = svc().searchSession(userId, query, sessionId,
                limit != null ? limit : 10);
            return Map.of("code", 200, "results", results, "total", results.size());
        } catch (Exception e) {
            log.error("session_search error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed: " + e.getMessage());
        }
    }

    public static String promptWrite() {
        return "写入记忆到长期记忆库。当用户要求「记住」「记录」或主动透露个人信息/项目信息时使用。"
            + "【重要】一句话含多种类型信息时应拆成多次调用分别写入，如「我是医生助理，回复要幽默」→ IDENTITY + PREFERENCE。"
            + "类型选择：IDENTITY=身份(我是谁), PREFERENCE=偏好(喜欢/不喜欢), PRACTICE=惯例习惯(一贯怎么做), "
            + "PROJECT_PORTRAIT=项目画像(需指定chapter), PROJECT_JOURNAL=项目流水, PROJECT_LESSON=项目教训(踩坑+修正)。";
    }

    public static String promptSearch() {
        return "搜索记忆库：按语义查询记忆，可按类型过滤。";
    }

    public static String promptSessionSearch() {
        return "搜索会话原文：在历史聊天消息中查找相关内容。";
    }

    private String currentUserId() {
        return com.winning.ihs.agentrt.base.server.RequestCtx.currentUserId();
    }

    private String currentScope() {
        // 优先使用 RequestCtx 中已解析的 workspaceScope
        String scope = com.winning.ihs.agentrt.base.server.RequestCtx.currentWorkspaceScope();
        if (scope != null && !scope.isBlank()) return scope;

        // 否则从 session directory 解析
        String directory = com.winning.ihs.agentrt.base.server.RequestCtx.sessionDirectory();
        if (directory != null && !directory.isBlank()) {
            return com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.resolve(null, directory);
        }

        return "";
    }
}
