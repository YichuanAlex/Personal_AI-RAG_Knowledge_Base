package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;

/**
 * Query 改写/扩展器 —— 对应 Phase 2 多轮对话 query 补全 + 关键词扩展。
 * <p>
 * 用 LLM 把"那个药有什么副作用"补全为"二甲双胍有什么副作用"，
 * 或把短 query 扩展出额外关键词用于 BM25 路召回。
 * </p>
 * <p>
 * 默认关闭（queryTransform.enabled=false），ChatClient 不可用自动跳过。
 * </p>
 */
public class QueryTransformer {

    private static final Logger log = LoggerFactory.getLogger(QueryTransformer.class);

    private static final String EXPAND_PROMPT =
            "你是一个查询优化助手。给定用户查询，请生成 %d 个相关关键词或同义短语，" +
            "用逗号分隔。只输出关键词，不要加任何前缀或解释。\n\n查询：%s";

    private final ChatClient.Builder chatClientBuilder;
    private final RagProperties properties;

    public QueryTransformer(ChatClient.Builder chatClientBuilder, RagProperties properties) {
        this.chatClientBuilder = chatClientBuilder;
        this.properties = properties;
    }

    /**
     * 对原始 query 做关键词扩展，返回扩展后的查询文本（原 query + 扩展关键词）。
     * 不可用时返回原 query 不变。
     */
    public String transform(String query) {
        if (chatClientBuilder == null || query == null || query.isEmpty()) {
            return query;
        }

        try {
            int maxKeywords = properties.getSearch().getQueryTransform().getMaxExpandedKeywords();
            String prompt = String.format(EXPAND_PROMPT, maxKeywords, query);

            ChatClient client = chatClientBuilder.build();
            String expanded = client.prompt().user(prompt).call().content();

            if (expanded != null && !expanded.isBlank()) {
                // 原 query + 扩展关键词（用空格拼接，BM25 路会分词）
                String transformed = query + " " + expanded.replace(",", " ").replace("，", " ");
                log.debug("QueryTransformer: '{}' → '{}'", query, transformed);
                return transformed;
            }
        } catch (Exception e) {
            log.debug("QueryTransformer unavailable: {}", e.getMessage());
        }
        return query;
    }
}
