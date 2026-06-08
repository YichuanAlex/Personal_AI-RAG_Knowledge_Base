package com.winning.ihs.agentrt.chat.compact;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
    * 错误分类器 — 从 LLM 提供商的错误消息中识别 PTL (Prompt Too Long) 及其他错误类型
    * <p>
    * 覆盖多个 LLM 提供商的错误格式：
    * OpenAI: "prompt is too long", "context length exceeded", "maximum context length"
    * "too many tokens", "token limit exceeded"
    * Anthropic: "prompt is too long", "input is too long"
    * Google/Gemini: "context length exceeded"
    * DashScope/Qwen: "超出上下文长度", "输入过长", "token 数超限"
    * "range of input length", "input_too_long", "输入长度"
    * 通用: "400 Bad Request"（含 token/context/length/长度 等关键词时）
    * <p>
    * 分类优先级：PTL > RATE_LIMIT > SERVER_ERROR > NETWORK_ERROR > UNKNOWN
 */
public class ErrorClassifier {

    private static final Logger log = LoggerFactory.getLogger(ErrorClassifier.class);

    // ==== PTL 关键词（小写匹配） ====

    private static final List<String> PTL_KEYWORDS = List.of(
            // 英文
            "prompt is too long",
            "context length exceeded",
            "maximum context length",
            "too many tokens",
            "input is too long",
            "token limit exceeded",
            // DashScope / 通义千问
            "range of input length",
            "input length should be",
            "input_too_long",
            // 中文
            "超出上下文长度",
            "输入过长",
            "输入长度",
            "token 数超限",
            "超出模型上下文"
    );

    /** PTL 特殊规则：含 "400 bad request" 时还需同时含 token/context/length 关键词才算 PTL */
    private static final String PTL_400_PREFIX = "400 bad request";
    private static final List<String> PTL_400_REQUIRED_SUBKEYWORDS = List.of(
            "token", "context", "length", "长度", "too long", "exceed"
    );

    // ==== RATE_LIMIT 关键词 ====

    private static final List<String> RATE_LIMIT_KEYWORDS = List.of(
            "rate limit",
            "too many requests",
            "429",
            "请求频率过高"
    );

    // ==== SERVER_ERROR 关键词 ====

    private static final List<String> SERVER_ERROR_KEYWORDS = List.of(
            "500",
            "internal server error",
            "server error",
            "503",
            "服务暂时不可用"
    );

    // ==== NETWORK_ERROR 关键词 ====

    private static final List<String> NETWORK_ERROR_KEYWORDS = List.of(
            "connection timeout",
            "network error",
            "connect exception",
            "连接超时"
    );

    // ==== 工具类，禁止实例化 ====

    private ErrorClassifier() {
    }

    /**
        * 对错误消息字符串进行分类
        * <p>
        * 分类优先级：PTL > RATE_LIMIT > SERVER_ERROR > NETWORK_ERROR > UNKNOWN
        * PTL 特殊规则："400 Bad Request" 仅当同时含 token/context 关键词时才归类为 PTL
        * @param errorMessage 错误消息字符串
        * @return 错误分类结果
     */
    public static ErrorClassification classify(String errorMessage) {
        if (errorMessage == null || errorMessage.isEmpty()) {
            return ErrorClassification.UNKNOWN;
        }

        String lowerMessage = errorMessage.toLowerCase();

        // PTL 检测优先级最高
        if (isPtl(lowerMessage)) {
            log.debug("错误分类: PTL, 消息={}", errorMessage);
            return ErrorClassification.PTL;
        }

        // 速率限制
        if (matchesAny(lowerMessage, RATE_LIMIT_KEYWORDS)) {
            log.debug("错误分类: RATE_LIMIT, 消息={}", errorMessage);
            return ErrorClassification.RATE_LIMIT;
        }

        // 服务端错误
        if (matchesAny(lowerMessage, SERVER_ERROR_KEYWORDS)) {
            log.debug("错误分类: SERVER_ERROR, 消息={}", errorMessage);
            return ErrorClassification.SERVER_ERROR;
        }

        // 网络错误
        if (matchesAny(lowerMessage, NETWORK_ERROR_KEYWORDS)) {
            log.debug("错误分类: NETWORK_ERROR, 消息={}", errorMessage);
            return ErrorClassification.NETWORK_ERROR;
        }

        log.debug("错误分类: UNKNOWN, 消息={}", errorMessage);
        return ErrorClassification.UNKNOWN;
    }

    /**
        * 判断错误消息是否为 PTL 错误
        * <p>
        * 匹配规则：
        * 1. 直接匹配 PTL_KEYWORDS 中的任一关键词
        * 2. 含 "400 bad request" 时，还需同时含 token/context 关键词才算 PTL
        * @param lowerMessage 已转为小写的错误消息
        * @return true 表示是 PTL 错误
     */
    private static boolean isPtl(String lowerMessage) {
        // 规则 1：直接匹配 PTL 关键词
        if (matchesAny(lowerMessage, PTL_KEYWORDS)) {
            return true;
        }

        // 规则 2：含 "400 bad request" 时需同时含 token/context 关键词
        if (lowerMessage.contains(PTL_400_PREFIX)) {
            for (String subKeyword : PTL_400_REQUIRED_SUBKEYWORDS) {
                if (lowerMessage.contains(subKeyword)) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
        * 通用关键词匹配 — 检查消息是否包含关键词列表中的任一关键词
        * @param lowerMessage 已转为小写的消息
        * @param keywords     关键词列表（均为小写）
        * @return true 表示匹配到任一关键词
     */
    private static boolean matchesAny(String lowerMessage, List<String> keywords) {
        for (String keyword : keywords) {
            if (lowerMessage.contains(keyword)) {
                return true;
            }
        }
        return false;
    }
}