package com.winning.ihs.agentrt.chat.compact;

/**
    * 错误分类枚举 — 从 LLM 提供商的错误消息中识别错误类型
    * <p>
    * 不同类型对应不同的处理策略：
    * PTL          → L5 紧急降级（Prompt Too Long）
    * RATE_LIMIT   → 重试（带退避）
    * SERVER_ERROR → 重试（服务端 5xx）
    * NETWORK_ERROR → 重试（网络连接）
    * UNKNOWN      → 未识别，兜底处理
 */
public enum ErrorClassification {

    /** PTL — Prompt 太长错误，需跳 L5 紧急降级 */
    PTL,

    /** 速率限制 */
    RATE_LIMIT,

    /** 服务端错误（500/503 等） */
    SERVER_ERROR,

    /** 网络错误（连接超时等） */
    NETWORK_ERROR,

    /** 未识别错误 */
    UNKNOWN
}