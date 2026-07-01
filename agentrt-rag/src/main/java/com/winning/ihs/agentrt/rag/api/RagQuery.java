package com.winning.ihs.agentrt.rag.api;

import java.util.Map;

/**
 * RAG 检索查询参数。
 */
public record RagQuery(
        String query,
        String workspaceScope,          // 隔离键，复用记忆系统语义
        String collection,              // 知识集合/库名，可空=默认
        Map<String, String> filters,    // 结构化过滤：疾病/科室/阶段等
        int topK,
        double minScore,                // 相关度阈值，低于此不返回
        RetrieveMode mode               // 检索模式
) {}
