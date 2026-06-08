package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.msg.token.CacheTokens;
import com.winning.ihs.agentrt.msg.token.TokenUsage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
    * 从 Spring AI 流式 {@link ChatResponse} 各层 metadata 提取 token 用量（兼容 DashScope OpenAI 兼容模式）
 */
final class UsageExtractor {

    private UsageExtractor() {
    }

    static void capture(ChatResponse chunk, AtomicReference<TokenUsage> target) {
        if (chunk == null || target == null) {
            return;
        }
        if (chunk.getMetadata() != null && chunk.getMetadata().getUsage() != null) {
            merge(target, fromSpringUsage(chunk.getMetadata().getUsage()));
        }
        if (chunk.getResult() != null && chunk.getResult().getMetadata() != null) {
            merge(target, fromGenerationMetadata(chunk.getResult().getMetadata()));
        }
    }

    private static void merge(AtomicReference<TokenUsage> target, TokenUsage incoming) {
        if (incoming == null || !hasNonZeroTokens(incoming)) {
            return;
        }
        target.set(incoming);
    }

    private static boolean hasNonZeroTokens(TokenUsage u) {
        return u.getInput() > 0 || u.getOutput() > 0 || u.getReasoning() > 0;
    }

    private static TokenUsage fromSpringUsage(Usage usage) {
        if (usage == null) {
            return null;
        }
        return TokenUsage.builder()
                .input(intOrZero(usage.getPromptTokens()))
                .output(intOrZero(usage.getCompletionTokens()))
                .reasoning(0)
                .cache(CacheTokens.builder().read(0).write(0).build())
                .build();
    }

    private static TokenUsage fromGenerationMetadata(ChatGenerationMetadata metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        Object usageObj = metadata.get("usage");
        if (usageObj instanceof Map<?, ?> usageMap) {
            @SuppressWarnings("unchecked")
            TokenUsage fromMap = fromUsageMap((Map<String, Object>) usageMap);
            if (fromMap != null) {
                return fromMap;
            }
        }
        if (usageObj instanceof Usage u) {
            return fromSpringUsage(u);
        }
        java.util.Map<String, Object> flat = new java.util.LinkedHashMap<>();
        for (var entry : metadata.entrySet()) {
            flat.put(entry.getKey(), entry.getValue());
        }
        return fromUsageMap(flat);
    }

    @SuppressWarnings("unchecked")
    private static TokenUsage fromMetadataMap(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        Object usageObj = metadata.get("usage");
        if (usageObj instanceof Map<?, ?> usageMap) {
            return fromUsageMap((Map<String, Object>) usageMap);
        }
        if (usageObj instanceof Usage u) {
            return fromSpringUsage(u);
        }
        return fromUsageMap(metadata);
    }

    private static TokenUsage fromUsageMap(Map<String, Object> map) {
        int input = firstInt(map,
                "prompt_tokens", "input_tokens", "promptTokens", "inputTokens");
        int output = firstInt(map,
                "completion_tokens", "output_tokens", "completionTokens", "outputTokens");
        int reasoning = firstInt(map, "reasoning_tokens", "reasoningTokens");
        if (input == 0 && output == 0 && reasoning == 0) {
            return null;
        }
        return TokenUsage.builder()
                .input(input)
                .output(output)
                .reasoning(reasoning)
                .cache(CacheTokens.builder().read(0).write(0).build())
                .build();
    }

    private static int firstInt(Map<String, Object> map, String... keys) {
        for (String key : keys) {
            Object v = map.get(key);
            if (v instanceof Number n) {
                return n.intValue();
            }
        }
        return 0;
    }

    private static int intOrZero(Integer value) {
        return value != null ? value : 0;
    }
}
