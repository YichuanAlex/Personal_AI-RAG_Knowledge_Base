package com.winning.ihs.agentrt.rag.api;

/**
 * 文档列表请求 —— api 包新增，不动既有。
 */
public record ListDocsRequest(
        String collection,
        String workspaceScope,
        String keyword,          // 可空：标题/内容模糊搜索
        int offset,
        int limit
) {
    public static final int DEFAULT_LIMIT = 20;
}
