package com.winning.ihs.agentrt.tools.mem;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.StaleValidator;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;
import java.util.Map;

/** 记忆管理工具 — 提供 memory_get/memory_append/memory_write/memory_search/memory_list/memory_delete/memory_validate 七个操作 */
public class MemoryTool {

    // ===== memory_get 提示词 =====
    private static final String PROMPT_EN_GET =
            "Read memory content at a given path. Use this to retrieve stored facts, preferences, decisions, or daily notes.\n\n" +
            "Paths follow the pattern:\n" +
            "- MEMORY — persistent long-term facts and preferences\n" +
            "- memory/YYYY-MM-DD — daily notes\n" +
            "- memory/YYYY-MM-DD-slug — named daily entry\n\n" +
            "Returns the text content. Use from and lines to read a subset of lines.";

    private static final String PROMPT_ZH_GET =
            "读取指定路径的内存内容。用于获取存储的事实、偏好、决策或日常笔记。\n\n" +
            "路径遵循以下模式：\n" +
            "- MEMORY — 持久化的长期事实和偏好\n" +
            "- memory/YYYY-MM-DD — 日常笔记\n" +
            "- memory/YYYY-MM-DD-slug — 带名称的日常条目\n\n" +
            "返回文本内容。可使用 from 和 lines 参数读取部分行。";

    /** 根据语言配置返回 memory_get 提示词 */
    public static String promptGet() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH_GET : PROMPT_EN_GET;
    }

    // ===== memory_append 提示词 =====
    private static final String PROMPT_EN_APPEND =
            "Append content to a memory entry at the given path. If the entry does not exist, it will be created. " +
            "Use when the user says 'remember this', makes a decision, states a preference, records a key fact, adds a todo, notes an error and its fix.\n\n" +
            "Paths follow the pattern:\n" +
            "- MEMORY — long-term memory; use Markdown sections\n" +
            "- memory/YYYY-MM-DD — daily memory\n" +
            "- memory/YYYY-MM-DD-slug — named daily entry\n\n" +
            "Content must be Markdown with at least one ## heading.\n\n" +
            "Optional type parameter — one of: USER_IDENTITY, USER_PREFERENCE, EMOTION, PROJECT_FACT, PROJECT_PROCEDURE, PROJECT_OVERVIEW, FEEDBACK_DETAIL. " +
            "If omitted, type is inferred from path and content automatically.";

    private static final String PROMPT_ZH_APPEND =
            "向指定路径的内存条目追加内容。如果条目不存在，将自动创建。" +
            "当用户说\"记住这个\"、做出决策、表达偏好、记录关键事实、添加待办、记录错误及其修复时使用。\n\n" +
            "路径遵循以下模式：\n" +
            "- MEMORY — 长期记忆；使用 Markdown 分节\n" +
            "- memory/YYYY-MM-DD — 日常记忆\n" +
            "- memory/YYYY-MM-DD-slug — 带名称的日常条目\n\n" +
            "内容必须为 Markdown，且至少包含一个 ## 标题。\n\n" +
            "可选 type 参数 — 取值: USER_IDENTITY(身份), USER_PREFERENCE(偏好), EMOTION(情感), PROJECT_FACT(事实), " +
            "PROJECT_PROCEDURE(程序), PROJECT_OVERVIEW(项目全景), FEEDBACK_DETAIL(反馈明细)。省略则自动推断。";

    /** 根据语言配置返回 memory_append 提示词 */
    public static String promptAppend() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH_APPEND : PROMPT_EN_APPEND;
    }

    // ===== memory_write 提示词 =====
    private static final String PROMPT_EN_WRITE =
            "Overwrite the entire content of a memory entry at the given path. If the entry does not exist, it will be created. " +
            "Use when you need to replace the full content, e.g. to clean up or reorganize stored information. For appending, prefer memory_append instead.\n\n" +
            "Paths follow the pattern:\n" +
            "- MEMORY — long-term memory\n" +
            "- memory/YYYY-MM-DD — daily notes\n" +
            "- memory/YYYY-MM-DD-slug — named daily entry\n\n" +
            "Content must be Markdown with at least one ## heading.\n\n" +
            "Optional type parameter — one of: USER_IDENTITY, USER_PREFERENCE, EMOTION, PROJECT_FACT, PROJECT_PROCEDURE, PROJECT_OVERVIEW, FEEDBACK_DETAIL. " +
            "If omitted, type is inferred from path and content automatically.";

    private static final String PROMPT_ZH_WRITE =
            "覆盖指定路径的内存条目的全部内容。如果条目不存在，将自动创建。" +
            "当你需要替换完整内容时使用，例如清理或重新整理存储的信息。追加内容请优先使用 memory_append。\n\n" +
            "路径遵循以下模式：\n" +
            "- MEMORY — 长期记忆\n" +
            "- memory/YYYY-MM-DD — 日常笔记\n" +
            "- memory/YYYY-MM-DD-slug — 带名称的日常条目\n\n" +
            "内容必须为 Markdown，且至少包含一个 ## 标题。\n\n" +
            "可选 type 参数 — 取值: USER_IDENTITY(身份), USER_PREFERENCE(偏好), EMOTION(情感), PROJECT_FACT(事实), " +
            "PROJECT_PROCEDURE(程序), PROJECT_OVERVIEW(项目全景), FEEDBACK_DETAIL(反馈明细)。省略则自动推断。";

    /** 根据语言配置返回 memory_write 提示词 */
    public static String promptWrite() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH_WRITE : PROMPT_EN_WRITE;
    }

    // ===== memory_search 提示词 =====
    private static final String PROMPT_EN_SEARCH =
            "Search through stored memories using hybrid search (vector similarity + BM25 full-text). Returns matching snippets ranked by relevance.\n\n" +
            "Use this before answering questions about historical decisions, dates, people, preferences, or to-dos. " +
            "Search first, then use memory_get if you need the full content of a specific entry.\n\n" +
            "Results include path, snippet, and relevance score.";

    private static final String PROMPT_ZH_SEARCH =
            "通过混合搜索（向量相似度 + BM25全文搜索）检索存储的记忆。返回按相关性排序的匹配片段。\n\n" +
            "在回答关于历史决策、日期、人物、偏好或待办的问题之前使用此工具。" +
            "先搜索，然后使用 memory_get 获取特定条目的完整内容。\n\n" +
            "结果包含路径、片段和相关性评分。";

    /** 根据语言配置返回 memory_search 提示词 */
    public static String promptSearch() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH_SEARCH : PROMPT_EN_SEARCH;
    }

    // ===== memory_list 提示词 =====
    private static final String PROMPT_EN_LIST =
            "List all memory paths in a directory.";

    private static final String PROMPT_ZH_LIST =
            "列出目录中的所有内存路径。";

    /** 根据语言配置返回 memory_list 提示词 */
    public static String promptList() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH_LIST : PROMPT_EN_LIST;
    }

    // ===== memory_delete 提示词 =====
    private static final String PROMPT_EN_DELETE =
            "Delete a memory entry at the given path. Use when the user explicitly asks to forget or remove stored information. " +
            "This action is irreversible — the content will be permanently removed.";

    private static final String PROMPT_ZH_DELETE =
            "删除指定路径的记忆条目。当用户明确要求忘记或移除已存储的信息时使用。" +
            "此操作不可逆 — 内容将被永久删除。";

    /** 根据语言配置返回 memory_delete 提示词 */
    public static String promptDelete() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH_DELETE : PROMPT_EN_DELETE;
    }

    // ===== memory_validate 提示词 =====
    private static final String PROMPT_EN_VALIDATE =
            "Validate whether a stored memory is still accurate and relevant. " +
            "Checks: does the referenced file still exist? Has the memory been updated recently (>30 days = stale)? " +
            "Returns a validation result with stale flag and details.";

    private static final String PROMPT_ZH_VALIDATE =
            "校验存储的记忆是否仍然准确和有效。" +
            "检查：引用的文件是否仍然存在？记忆是否最近更新过（>30天=陈旧）？" +
            "返回校验结果，包含陈旧标记和详细信息。";

    /** 根据语言配置返回 memory_validate 提示词 */
    public static String promptValidate() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH_VALIDATE : PROMPT_EN_VALIDATE;
    }

    public MemoryTool() { INSTANCE = this; }
    public static volatile MemoryTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(MemoryTool.class);

    private static String effectiveUserId(String userId) {
        String ctxUserId = RequestCtx.currentUserId();
        if (ctxUserId != null) return ctxUserId;
        return userId != null ? userId : "usr_default";
    }

    /** 推断记忆类型 — 优先使用 LLM 指定的 type，否则从 path+content 自动推断 */
    private static MemoryType inferType(String type, String path, String content) {
        if (type != null && !type.isBlank()) {
            MemoryType specified = MemoryType.fromString(type);
            if (specified != null) return specified;
        }
        MemoryType fromPath = MemoryType.inferFromPath(path);
        if (fromPath != MemoryType.PROJECT_FACT) return fromPath;
        return MemoryType.inferFromContent(content);
    }

    private static MemoryService svc() {
        return MemoryService.INSTANCE;
    }

    private static Map<String, Object> disabledResult() {
        return Map.of("code", 403, "message", "Memory is disabled (agentrt.memory.enabled=false)");
    }

    @Tool(name = "memory_get", description = "Read a memory entry by directory, userId, and path")
    public Map<String, Object> memoryGet(
            @ToolParam(description = "Memory directory") String directory,
            @ToolParam(description = "User ID", required = false) String userId,
            @ToolParam(description = "Memory path/key") String path) {
        if (!MemoryToolSupport.isEnabled()) return disabledResult();
        log.info("=== Tool call: memory_get === dir={}, path={}", directory, path);
        try {
            var memory = svc().get(directory, effectiveUserId(userId), path);
            if (memory == null) {
                return Map.of("code", 404, "message", "Memory not found");
            }
            return Map.of("code", 200, "content", memory.getContent(), "path", memory.getPath(), "updatedAt", memory.getUpdatedAt());
        } catch (Exception e) {
            log.error("memory_get error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed to get memory: " + e.getMessage());
        }
    }

    @Tool(name = "memory_append", description = "Append content to an existing memory entry, or create if not exists")
    public Map<String, Object> memoryAppend(
            @ToolParam(description = "Memory directory") String directory,
            @ToolParam(description = "User ID", required = false) String userId,
            @ToolParam(description = "Memory path/key") String path,
            @ToolParam(description = "Content to append") String content,
            @ToolParam(description = "Memory type (USER_IDENTITY/USER_PREFERENCE/EMOTION/PROJECT_FACT/PROJECT_PROCEDURE/PROJECT_OVERVIEW/FEEDBACK_DETAIL), auto-inferred if omitted", required = false) String type,
            @ToolParam(description = "Short description of this memory entry", required = false) String description) {
        if (!MemoryToolSupport.isEnabled()) return disabledResult();
        log.info("=== Tool call: memory_append === dir={}, path={}, type={}", directory, path, type);
        try {
            MemoryType inferredType = inferType(type, path, content);
            var memory = svc().append(directory, effectiveUserId(userId), path, content, inferredType, description);
            if (memory == null) {
                return Map.of("code", 409, "message", "Append rejected: content hash mismatch, blocked by ContentScanner, or duplicates avatar .agent baseline");
            }
            return Map.of("code", 200, "path", memory.getPath(), "type", memory.getType() != null ? memory.getType().name() : inferredType.name(), "updatedAt", memory.getUpdatedAt());
        } catch (Exception e) {
            log.error("memory_append error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed to append memory: " + e.getMessage());
        }
    }

    @Tool(name = "memory_write", description = "Write or overwrite a memory entry")
    public Map<String, Object> memoryWrite(
            @ToolParam(description = "Memory directory") String directory,
            @ToolParam(description = "User ID", required = false) String userId,
            @ToolParam(description = "Memory path/key") String path,
            @ToolParam(description = "Content to write") String content,
            @ToolParam(description = "Memory type (USER_IDENTITY/USER_PREFERENCE/EMOTION/PROJECT_FACT/PROJECT_PROCEDURE/PROJECT_OVERVIEW/FEEDBACK_DETAIL), auto-inferred if omitted", required = false) String type,
            @ToolParam(description = "Short description of this memory entry", required = false) String description) {
        if (!MemoryToolSupport.isEnabled()) return disabledResult();
        log.info("=== Tool call: memory_write === dir={}, path={}, type={}", directory, path, type);
        try {
            MemoryType inferredType = inferType(type, path, content);
            var memory = svc().write(directory, effectiveUserId(userId), path, content, inferredType, description);
            if (memory == null) {
                String baseline = com.winning.ihs.agentrt.core.avatar.AvatarMemoryConflictPolicy.resolveBaselinePrompt();
                if (baseline != null
                        && com.winning.ihs.agentrt.core.avatar.AvatarMemoryConflictPolicy.shouldRejectWrite(
                                inferredType, content, baseline)) {
                    return Map.of("code", 409,
                            "message", "Write rejected: content duplicates avatar .agent baseline; update .agent and republish for durable persona changes");
                }
                return Map.of("code", 403, "message", "Write blocked by ContentScanner (dangerous content detected)");
            }
            return Map.of("code", 200, "path", memory.getPath(), "type", memory.getType() != null ? memory.getType().name() : inferredType.name(), "updatedAt", memory.getUpdatedAt());
        } catch (Exception e) {
            log.error("memory_write error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed to write memory: " + e.getMessage());
        }
    }

    @Tool(name = "memory_search", description = "Search memories using hybrid search (vector similarity + BM25 full-text)")
    public Map<String, Object> memorySearch(
            @ToolParam(description = "Search query text") String query,
            @ToolParam(description = "Memory directory", required = false) String directory,
            @ToolParam(description = "User ID", required = false) String userId,
            @ToolParam(description = "Maximum results to return, defaults to 10", required = false) Integer maxResults,
            @ToolParam(description = "Minimum similarity score threshold, defaults to 0.5", required = false) Double minScore) {
        if (!MemoryToolSupport.isEnabled()) return disabledResult();
        log.info("=== Tool call: memory_search === query={}", query);
        try {
            int max = maxResults != null ? maxResults : 10;
            double min = minScore != null ? minScore : 0.5;
            var results = svc().hybridSearch(query, directory, effectiveUserId(userId), max, min);
            return Map.of("code", 200, "results", results, "count", results.size());
        } catch (Exception e) {
            log.error("memory_search error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed to search memory: " + e.getMessage());
        }
    }

    @Tool(name = "memory_list", description = "List all memory paths in a directory")
    public Map<String, Object> memoryList(
            @ToolParam(description = "Memory directory") String directory,
            @ToolParam(description = "User ID", required = false) String userId) {
        if (!MemoryToolSupport.isEnabled()) return disabledResult();
        log.info("=== Tool call: memory_list === dir={}", directory);
        try {
            List<String> paths = svc().listPaths(directory, effectiveUserId(userId));
            return Map.of("code", 200, "paths", paths, "count", paths.size());
        } catch (Exception e) {
            log.error("memory_list error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed to list memory paths: " + e.getMessage());
        }
    }

    @Tool(name = "memory_delete", description = "Delete a memory entry permanently")
    public Map<String, Object> memoryDelete(
            @ToolParam(description = "Memory directory") String directory,
            @ToolParam(description = "User ID", required = false) String userId,
            @ToolParam(description = "Memory path/key to delete") String path) {
        if (!MemoryToolSupport.isEnabled()) return disabledResult();
        log.info("=== Tool call: memory_delete === dir={}, path={}", directory, path);
        try {
            svc().remove(directory, effectiveUserId(userId), path);
            return Map.of("code", 200, "message", "Memory deleted", "path", path);
        } catch (Exception e) {
            log.error("memory_delete error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed to delete memory: " + e.getMessage());
        }
    }

    @Tool(name = "memory_validate", description = "Validate whether a stored memory is still accurate and relevant")
    public Map<String, Object> memoryValidate(
            @ToolParam(description = "File path referenced by the memory (to check existence)", required = false) String filePath,
            @ToolParam(description = "Memory path/key") String memoryPath,
            @ToolParam(description = "Age in days since last update") String ageDays) {
        if (!MemoryToolSupport.isEnabled()) return disabledResult();
        log.info("=== Tool call: memory_validate === memoryPath={}, ageDays={}", memoryPath, ageDays);
        try {
            boolean stale = false;
            String reason = "";

            if (filePath != null && !filePath.isBlank()) {
                StaleValidator.StaleCheckResult pathResult = StaleValidator.checkPath(filePath);
                if (pathResult.isStale()) {
                    stale = true;
                    reason += pathResult.getReason() + "; ";
                }
            }

            if (ageDays != null && !ageDays.isBlank()) {
                int age = Integer.parseInt(ageDays);
                long updatedAt = System.currentTimeMillis() - (age * 24L * 60 * 60 * 1000);
                StaleValidator.StaleCheckResult ageResult = StaleValidator.checkAge(updatedAt);
                if (ageResult.isStale()) {
                    stale = true;
                    reason += ageResult.getReason() + "; ";
                }
            }

            return Map.of("code", 200, "stale", stale, "path", memoryPath,
                "reason", reason.isEmpty() ? "memory is current and valid" : reason);
        } catch (Exception e) {
            log.error("memory_validate error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed to validate memory: " + e.getMessage());
        }
    }

}