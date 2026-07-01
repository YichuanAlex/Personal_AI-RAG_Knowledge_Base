package com.winning.ihs.agentrt.rag.api;

/**
 * 摄入请求。
 */
public record IngestRequest(
        String collection,
        String workspaceScope,
        String docId,                   // 文档唯一标识，用于去重/覆盖
        DocumentSource source,
        IngestOptions options
) {}