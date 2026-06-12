package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.core.config.ProviderConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Token 估算器 V2 — 五层压缩管道的基础设施组件，按消息块类型分类估算 token。
 * <p>
 * 估算规则：
 * <ul>
 *   <li>文本块：chars/4（纯英文）或 chars/2（含中文，中文更密集），按中文字符占比线性混合</li>
 *   <li>代码块：chars/3.5（代码 token 密度更高）</li>
 *   <li>工具结果块：chars/4 + 每个工具结果额外 padding 200 tokens</li>
 *   <li>Reasoning 块：chars/4</li>
 *   <li>图片：固定 2000 tokens/image</li>
 *   <li>最终结果乘以安全系数 4/3（约 33% 冗余）</li>
 * </ul>
 * <p>
 * standalone 纯 Java 类，不依赖 Spring。构造函数可选接收 CompactionConfig。
 */
public class L0TokenEstimatorV2 {

    // 安全系数，用于补偿估算偏差（约 33% 冗余）
    public static final double SAFETY_FACTOR = 4.0 / 3.0;

    // 工具结果固定 padding，补偿工具调用的额外开销（如 JSON 结构、调用元信息等）
    public static final int TOOL_RESULT_PADDING = 200;

    // 每张图片的固定 token 开销
    public static final int IMAGE_TOKENS = 2000;

    // 各模型的 token 上限映射表（provider 未配置时的兜底）
    private static final Map<String, Integer> MODEL_TOKEN_LIMITS = Map.of(
            "glm-5.1", 128000,
            "claude-sonnet-4-6", 200000,
            "deepseek-v4-pro", 128000,
            "qwen3.6-plus", 128000,
            "gpt-4o", 128000,
            "qwen-max", 32000,
            "qwen-plus", 128000,
            "deepseek-chat", 64000
    );

    /** 模糊匹配时按 key 长度降序，避免短 key 误命中（如 qwen 抢在 qwen-max 前） */
    private static final List<Map.Entry<String, Integer>> FUZZY_MODEL_LIMITS = buildFuzzyModelLimits();

    private static List<Map.Entry<String, Integer>> buildFuzzyModelLimits() {
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(MODEL_TOKEN_LIMITS.entrySet());
        entries.sort((a, b) -> b.getKey().length() - a.getKey().length());
        return List.copyOf(entries);
    }

    // 默认 token 上限
    private static final int DEFAULT_TOKEN_LIMIT = 128000;

    // 可选配置（暂未使用，为后续扩展预留）
    private final CompactionConfig config;

    /**
     * 默认构造，不使用配置。
     */
    public L0TokenEstimatorV2() {
        this.config = null;
    }

    /**
     * 接收可选 CompactionConfig 的构造函数。
     *
     * @param config 压缩配置，可为 null
     */
    public L0TokenEstimatorV2(CompactionConfig config) {
        this.config = config;
    }

    // ========== 公开估算方法 ==========

    /**
     * 估算单条消息的 token 数（含安全系数）。
     * 实例方法，委托给静态方法执行。
     *
     * @param message 单条消息
     * @return 估算的 token 数
     */
    public int estimateTokens(ChatMessage message) {
        if (message == null || message.getParts() == null) {
            return 0;
        }
        return estimateTokens(List.of(message));
    }

    /**
     * 估算消息列表的总 token 数（含安全系数）。
     * 按块类型分别估算后汇总并乘以安全系数。
     * 静态方法，可从外部静态调用。
     *
     * @param messages 消息列表
     * @return 估算的总 token 数
     */
    public static int estimateTokens(List<ChatMessage> messages) {
        return estimateTokensInternal(messages, true);
    }

    /**
     * 中性估算（不含 4/3 安全系数）— 专用于溢出阈值比对，避免与 ratio/buffer 三重叠加。
     */
    public static int estimateTokensNeutral(List<ChatMessage> messages) {
        return estimateTokensInternal(messages, false);
    }

    /**
     * 按 L0 工具结果口径估算字符数对应的 token（含安全系数），供 L2/L3 节省量统计。
     */
    public static int estimateCharsAsTokens(long charCount) {
        if (charCount <= 0) {
            return 0;
        }
        return (int) Math.ceil((charCount / 4.0) * SAFETY_FACTOR);
    }

    private static int estimateTokensInternal(List<ChatMessage> messages, boolean applySafetyFactor) {
        if (messages == null || messages.isEmpty()) {
            return 0;
        }

        double total = 0;
        for (ChatMessage msg : messages) {
            if (msg.getParts() == null) {
                continue;
            }
            for (MessagePart part : msg.getParts()) {
                total += estimateBlock(part);
            }
        }

        return applySafetyFactor
                ? (int) Math.ceil(total * SAFETY_FACTOR)
                : (int) Math.ceil(total);
    }

    /**
     * 估算单个消息块的 token 数（不含安全系数）。
     * <p>
     * 按块类型分类估算：
     * <ul>
     *   <li>TEXT: 文本按中英文比例混合，或代码按 chars/3.5</li>
     *   <li>TOOL: chars/4 + padding 200</li>
     *   <li>REASONING: chars/4</li>
     *   <li>PATCH: chars/3.5（代码密度）</li>
     *   <li>STEP_START/STEP_FINISH: 固定 10 tokens</li>
     *   <li>其他: 按文本估算</li>
     * </ul>
     *
     * @param part 消息块
     * @return 估算的 token 数（不含安全系数）
     */
    public static double estimateBlock(MessagePart part) {
        if (part == null || part.getType() == null) {
            return 0;
        }

        MsgPartType type = part.getType();

        if (type == MsgPartType.TEXT) {
            // 文本块：按中英文比例混合估算
            String text = part.getText();
            if (text == null || text.isEmpty()) {
                return 0;
            }
            // 检查是否为代码块（通过 tool 字段标记识别）
            if (isCodePart(part)) {
                return text.length() / 3.5;
            }
            return estimateTextTokens(text);

        } else if (type == MsgPartType.TOOL) {
            // 工具结果块：chars/4 + padding
            return estimateToolResultTokens(getToolOutput(part));

        } else if (type == MsgPartType.REASONING) {
            // thinking 块：chars/4
            String reasoning = part.getReasoning();
            if (reasoning != null && !reasoning.isEmpty()) {
                return reasoning.length() / 4.0;
            }
            // 如果 reasoning 字段为空，尝试用 text 字段
            String reasoningText = part.getText();
            if (reasoningText != null && !reasoningText.isEmpty()) {
                return reasoningText.length() / 4.0;
            }
            return 0;

        } else if (type == MsgPartType.STEP_START || type == MsgPartType.STEP_FINISH) {
            // 步骤标记：开销很小，估算固定 10 tokens
            return 10;

        } else if (type == MsgPartType.PATCH) {
            // 补丁块：按代码块估算（chars/3.5）
            String patchText = part.getText();
            if (patchText != null && !patchText.isEmpty()) {
                return patchText.length() / 3.5;
            }
            return 0;

        } else if (type == MsgPartType.COMPACT || type == MsgPartType.SUBTASK
                || type == MsgPartType.AGENT || type == MsgPartType.RETRY) {
            // 压缩摘要/子任务/代理/重试：按文本块估算
            String blockText = part.getText();
            if (blockText != null && !blockText.isEmpty()) {
                return estimateTextTokens(blockText);
            }
            return 0;

        } else {
            // 未识别类型：按 chars/3 估算（与旧版一致）
            String defaultText = part.getText();
            if (defaultText != null && !defaultText.isEmpty()) {
                return defaultText.length() / 3.0;
            }
            return 0;
        }
    }

    // ========== 公开辅助方法 ==========

    /**
     * 估算文本块的 token 数，自动检测中英文比例并混合估算。
     * <p>
     * 英文按 chars/4 估算，中文按 chars/2 估算，
     * 根据中文字符占比进行线性混合：
     * tokens = charCount * (1 + ratio) / 4
     *
     * @param text 文本内容
     * @return 估算的 token 数（不含安全系数）
     */
    public static double estimateTextTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }

        double ratio = detectChineseRatio(text);
        int charCount = text.length();

        // 混合估算：ratio 为中文字符占比
        // 英文部分 chars/4，中文部分 chars/2
        // 总 token = charCount * (ratio * 1/2 + (1 - ratio) * 1/4)
        //          = charCount * (1 + ratio) / 4
        double tokensPerChar = (1.0 + ratio) / 4.0;
        return charCount * tokensPerChar;
    }

    /**
     * 估算工具结果的 token 数。
     * <p>
     * 工具结果包含结构化 JSON 和输出内容，额外加 padding 补偿开销。
     *
     * @param output 工具输出文本
     * @return 估算的 token 数（不含安全系数）
     */
    public static double estimateToolResultTokens(String output) {
        if (output == null || output.isEmpty()) {
            return TOOL_RESULT_PADDING;
        }

        double textTokens = output.length() / 4.0;
        return textTokens + TOOL_RESULT_PADDING;
    }

    /**
     * 检测文本中中文字符占比。
     * <p>
     * 遍历所有字符，统计中文字符数量，除以总字符数（排除空白字符）。
     * 当中文字符占比 > 0.3 时，文本整体 token 密度更高，使用 chars/2 估算。
     *
     * @param text 待计算的文本
     * @return 中文字符占比，0.0 ~ 1.0；空文本返回 0.0
     */
    public static double detectChineseRatio(String text) {
        if (text == null || text.isEmpty()) {
            return 0.0;
        }

        int total = 0;   // 非空白字符总数
        int chinese = 0; // 中文字符数

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            // 排除空白字符（空格、制表符、换行等）不计入统计
            if (!Character.isWhitespace(c)) {
                total++;
                if (isChineseChar(c)) {
                    chinese++;
                }
            }
        }

        if (total == 0) {
            return 0.0;
        }

        return (double) chinese / total;
    }

    /**
     * 判断字符是否为中文字符。
     * 包含 CJK 统一汉字区域（U+4E00 ~ U+9FFF），
     * 以及 CJK 扩展 A 区域（U+3400 ~ U+4DBF）。
     *
     * @param c 待判断的字符
     * @return 是否为中文字符
     */
    public static boolean isChineseChar(char c) {
        // CJK 统一汉字基本区域 (U+4E00 ~ U+9FFF)
        return (c >= '一' && c <= '鿿')
                // CJK 扩展 A 区域 (U+3400 ~ U+4DBF)
                || (c >= '㐀' && c <= '䶿')
                // CJK 兼容汉字区域
                || (c >= '豈' && c <= '﫿');
    }

    /**
     * 获取指定模型的 token 上限。
     * <p>
     * 查找优先级（单一真相源，见 docs/设计方案/管道优化.md §3）：
     * <ol>
     *   <li>provider 配置的 context-window（agentrt.provider.&lt;p&gt;.models.&lt;m&gt;.context-window，&gt;0 时生效）</li>
     *   <li>内置默认表 MODEL_TOKEN_LIMITS（先精确匹配再模糊 contains 匹配）</li>
     *   <li>默认值 128000</li>
     * </ol>
     *
     * @param modelId 模型标识（如 "glm-5.1"、"wxp-dashscope/glm-5.1" 等）
     * @return 该模型的 token 上限
     */
    public static int getModelTokenLimit(String modelId) {
        if (modelId == null || modelId.isEmpty()) {
            return DEFAULT_TOKEN_LIMIT;
        }

        // 1. provider 配置优先（运维可配，无需改代码）
        int configured = providerConfiguredLimit(modelId);
        if (configured > 0) {
            return configured;
        }

        // 2. 内置默认表：精确匹配
        Integer limit = MODEL_TOKEN_LIMITS.get(modelId);
        if (limit != null) {
            return limit;
        }

        // 2b. 模糊匹配：最长 key 优先，避免短名误命中
        for (Map.Entry<String, Integer> entry : FUZZY_MODEL_LIMITS) {
            if (modelId.contains(entry.getKey())) {
                return entry.getValue();
            }
        }

        // 3. 最终兜底
        return DEFAULT_TOKEN_LIMIT;
    }

    /**
     * 从 provider 配置中查找模型的 context-window。
     * modelId 支持 "provider/model" 与裸 "model" 两种形式；未配置或配置为 0 时返回 0。
     */
    private static int providerConfiguredLimit(String modelId) {
        try {
            AgentRTProp props = AgentRTProp.INSTANCE;
            if (props == null || props.getProvider() == null) {
                return 0;
            }
            String bareModel = modelId.contains("/")
                    ? modelId.substring(modelId.indexOf('/') + 1)
                    : modelId;
            for (ProviderConfig provider : props.getProvider().values()) {
                if (provider == null || provider.getModels() == null) continue;
                for (Map.Entry<String, ProviderConfig.ModelConfig> entry : provider.getModels().entrySet()) {
                    ProviderConfig.ModelConfig mc = entry.getValue();
                    if (mc == null || mc.getContextWindow() <= 0) continue;
                    if (entry.getKey().equals(bareModel)
                            || bareModel.equals(mc.getId())
                            || entry.getKey().equals(modelId)) {
                        return mc.getContextWindow();
                    }
                }
            }
        } catch (Exception ignore) {
            // 配置体系未初始化（如纯单测环境）时静默回退内置表
        }
        return 0;
    }

    /**
     * 获取指定模型的 token 上限 — 向后兼容别名。
     * 委托给 {@link #getModelTokenLimit(String)}。
     *
     * @param modelId 模型标识
     * @return 该模型的 token 上限
     */
    public static int getTokenLimit(String modelId) {
        return getModelTokenLimit(modelId);
    }

    // ========== 内部辅助方法 ==========

    /**
     * 判断分片是否为代码块。
     * 通过 tool 字段标记识别：如果 TEXT 类型的分片带有 tool 字段，
     * 通常表示该文本是代码片段（如代码搜索结果、文件内容等）。
     */
    private static boolean isCodePart(MessagePart part) {
        return part.getType() == MsgPartType.TEXT
                && part.getTool() != null && !part.getTool().isEmpty();
    }

    /**
     * 获取工具分片的输出文本。
     * 优先从 ToolState 的 output 字段获取，其次从 text 字段获取。
     */
    private static String getToolOutput(MessagePart part) {
        ToolState state = part.getState();
        if (state != null && state.getOutput() != null) {
            return state.getOutput();
        }
        // 其次从 text 字段获取
        return part.getText();
    }
}