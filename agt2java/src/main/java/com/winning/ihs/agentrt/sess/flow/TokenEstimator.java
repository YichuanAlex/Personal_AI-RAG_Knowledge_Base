package com.winning.ihs.agentrt.sess.flow;

import java.util.List;
import java.util.Map;;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * Token estimation utility — counts approximate token usage from messages.
 * Mirrors TS SessionCompaction token estimation logic.
 */
// 令牌估算工具，从消息中计算近似令牌使用量，对应 TS 侧的 SessionCompaction 令牌估算逻辑
public class TokenEstimator {

    private TokenEstimator() { /* utility class */ }

    // 各模型的令牌上限映射表
    private static final Map<String, Integer> MODEL_TOKEN_LIMITS = Map.of(
            "glm-5.1", 128000,
            "claude-sonnet-4-6", 200000,
            "gpt-4o", 128000,
            "qwen-max", 32000,
            "qwen-plus", 128000,
            "deepseek-chat", 64000
    );

    // 默认令牌上限
    private static final int DEFAULT_TOKEN_LIMIT = 128000;

    /**
     * Estimate token count from messages. Rough estimate: 1 token ~ 3 chars.
     */
    // 从消息估算令牌数，粗略估算：1 令牌约等于 3 个字符
    public static int estimateTokens(List<ChatMessage> messages) {
        int totalChars = 0;
        for (ChatMessage msg : messages) {
            for (MessagePart part : msg.getParts()) {
                if (part.getText() != null) totalChars += part.getText().length();
                if (part.getType() == MsgPartType.TOOL && part.getState() != null
                        && part.getState().getOutput() != null) {
                    totalChars += part.getState().getOutput().length();
                }
            }
        }
        return totalChars / 3;
    }

    /**
     * Get token limit for a given model ID.
     */
    // 获取指定模型的令牌上限，先精确匹配再前缀匹配，最后使用默认值
    public static int getTokenLimit(String modelId) {
        if (modelId == null) return DEFAULT_TOKEN_LIMIT;
        Integer limit = MODEL_TOKEN_LIMITS.get(modelId);
        if (limit != null) return limit;
        for (Map.Entry<String, Integer> entry : MODEL_TOKEN_LIMITS.entrySet()) {
            if (modelId.startsWith(entry.getKey())) return entry.getValue();
        }
        return DEFAULT_TOKEN_LIMIT;
    }
}