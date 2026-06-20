package com.winning.ihs.agentrt.tools.mem;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;
import java.util.Map;

/** 搜索长期记忆 — memory_search */
public class MemorySearchTool extends MemoryTool {

    private static final String PROMPT_EN =
            "Search the memory store by semantic query. Optionally filter by memory types or include archived entries.";

    private static final String PROMPT_ZH = "搜索记忆库：按语义查询记忆，可按类型过滤。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }

    @Tool(name = "memory_search", description = "搜索记忆库，返回相关记忆条目。")
    public Map<String, Object> memorySearch(
            @ToolParam(description = "搜索查询") String query,
            @ToolParam(description = "可选，限定搜索类型列表", required = false) List<String> types,
            @ToolParam(description = "是否包含已归档记忆", required = false) Boolean includeArchived,
            @ToolParam(description = "返回条数上限", required = false) Integer limit) {
        return MemoryToolExecutor.search(query, types, includeArchived, limit);
    }
}
