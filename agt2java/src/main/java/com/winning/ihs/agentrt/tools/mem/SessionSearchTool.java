package com.winning.ihs.agentrt.tools.mem;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/** 搜索历史会话原文 — session_search */
public class SessionSearchTool extends MemoryTool {

    private static final String PROMPT_EN =
            "Search raw chat message history across past sessions by keyword or semantic query.";

    private static final String PROMPT_ZH = "搜索会话原文：在历史聊天消息中查找相关内容。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }

    @Tool(name = "session_search", description = "搜索历史会话中的聊天消息原文。")
    public Map<String, Object> sessionSearch(
            @ToolParam(description = "搜索关键词或语义查询") String query,
            @ToolParam(description = "可选，限定搜索指定 session", required = false) String sessionId,
            @ToolParam(description = "返回条数上限", required = false) Integer limit) {
        return MemoryToolExecutor.sessionSearch(query, sessionId, limit);
    }
}
