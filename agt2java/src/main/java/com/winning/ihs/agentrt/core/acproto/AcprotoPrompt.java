package com.winning.ihs.agentrt.core.acproto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.util.Map;


/**
 * ACP prompt builder — mirrors TS agent/acproto/AcprotoPrompt.ts.
 * Builds system and user prompts for ACP agent sessions.
 */
public class AcprotoPrompt {
    private static final Logger log = LoggerFactory.getLogger(AcprotoPrompt.class);

    /** 为 ACP 智能体构建系统提示词
     * @param agent ACP 智能体定义
     * @return 组装好的系统提示词字符串 */
    public String buildSystemPrompt(AcprotoAgent agent) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are ").append(agent.getName()).append(".\n\n");
        if (agent.getPrompt() != null && !agent.getPrompt().isEmpty()) {
            sb.append(agent.getPrompt()).append("\n\n");
        }
        if (agent.getCapabilities() != null && !agent.getCapabilities().isEmpty()) {
            sb.append("Capabilities: ").append(String.join(", ", agent.getCapabilities())).append("\n");
        }
        sb.append("Mode: ").append(agent.getMode() != null ? agent.getMode() : "editor").append("\n");
        log.debug("Built system prompt for agent {}: {} chars", agent.getName(), sb.length());
        return sb.toString();
    }

    /** 构建用户提示词，包装给定消息
     * @param message 用户消息内容
     * @return 格式化后的用户提示词字符串 */
    public String buildUserPrompt(String message) {
        return message;
    }
}