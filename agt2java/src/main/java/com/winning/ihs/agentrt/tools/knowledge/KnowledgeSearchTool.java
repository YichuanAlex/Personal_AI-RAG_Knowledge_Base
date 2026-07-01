package com.winning.ihs.agentrt.tools.knowledge;

import com.winning.ihs.agentrt.rag.api.KnowledgePassage;
import com.winning.ihs.agentrt.rag.api.RagQuery;
import com.winning.ihs.agentrt.rag.api.RagService;
import com.winning.ihs.agentrt.rag.api.RetrieveMode;
import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ToolScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;
import java.util.Map;

/**
 * 知识库检索工具 —— knowledge_search。
 * 对齐记忆设计 §7.8「knowledge_search 包装 RAG」。
 * 工具放在 agentrt 侧（而非 agentrt-rag）以解决 Maven 循环依赖：
 * agentrt-rag 不依赖 agentrt，KnowledgeSearchTool 在 agentrt 侧 import agentrt-rag.api 包。
 */
public class KnowledgeSearchTool extends AbstractAgentTool {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeSearchTool.class);

    private static final String PROMPT_EN =
            "Search the knowledge base (RAG) for domain-specific information, medical guidelines, or reference documents. "
          + "Use this when you need factual knowledge that is not in the conversation history.";

    private static final String PROMPT_ZH =
            "搜索知识库（RAG）：查找领域知识、医学指南或参考文档。需要对话历史之外的客观事实时使用。";

    @Override
    public ToolInfo info() {
        return ToolInfo.builder()
                .id("knowledge_search")
                .promptEn(PROMPT_EN)
                .promptZh(PROMPT_ZH)
                .build();
    }

    @Override
    public boolean isRegistered(ToolScope scope) {
        return KnowledgeToolSupport.isEnabled();
    }

    @Tool(name = "knowledge_search", description = "搜索知识库，返回相关的知识片段。")
    public Map<String, Object> knowledgeSearch(
            @ToolParam(description = "搜索查询") String query,
            @ToolParam(description = "可选，知识集合/库名", required = false) String collection,
            @ToolParam(description = "返回条数上限", required = false) Integer limit) {

        RagService svc = RagService.Holder.INSTANCE;
        if (svc == null) {
            log.warn("knowledge_search: RagService not initialized, returning empty");
            return Map.of("results", List.of(), "count", 0, "note", "RAG service unavailable");
        }

        try {
            // 从 Agent 上下文获取 workspaceScope
            String scope = "";
            try {
                String sid = ContextHolder.getSessionID();
                if (sid != null) {
                    var session = com.winning.ihs.agentrt.base.service.SessionService.INSTANCE;
                    if (session != null) {
                        var s = session.getById(sid);
                        if (s != null) {
                            scope = com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.resolve(null, s.getDirectory());
                        }
                    }
                }
            } catch (Exception ignored) { /* 非会话上下文降级为全局 */ }

            int topK = limit != null ? Math.min(Math.max(limit, 1), 20) : 5;
            RagQuery ragQuery = new RagQuery(query, scope, collection, null,
                    topK, 0.3, RetrieveMode.HYBRID);
            List<KnowledgePassage> results = svc.retrieve(ragQuery);

            List<Map<String, Object>> mapped = results.stream()
                    .map(p -> Map.<String, Object>of(
                            "content", p.content(),
                            "score", p.score(),
                            "source", p.sourceUri() != null ? p.sourceUri() : ""
                    ))
                    .toList();

            return Map.of("results", mapped, "count", mapped.size());
        } catch (Exception e) {
            log.error("knowledge_search failed: {}", e.getMessage(), e);
            return Map.of("results", List.of(), "count", 0, "error", e.getMessage());
        }
    }
}
