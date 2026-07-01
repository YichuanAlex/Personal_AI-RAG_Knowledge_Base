package com.winning.ihs.agentrt.rag.api;

/**
 * 删除请求。
 */
public record DeleteRequest(
        String docId,
        String collection,
        String workspaceScope
) {}