package com.winning.ihs.agentrt.core.skills;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.util.Map;


/**
 * 指令提示构建器 — 为会话构建指令级别的提示内容。
 * 生成工具使用指南、格式指令和会话上下文三部分提示文本，注入到 AI 模型系统提示中。
 */
public class InstructionPrompt {

    public InstructionPrompt() { INSTANCE = this; } // 构造方法 — 初始化全局单例
    public static volatile InstructionPrompt INSTANCE; // 全局单例引用
    private static final Logger log = LoggerFactory.getLogger(InstructionPrompt.class);

    /**
     * 为会话构建指令级别的提示内容 — 包含工具使用指南、格式指令和会话上下文三部分。
     *
     * @param sessionId 会话 ID
     * @return 格式化后的指令文本
     */

    public String build(String sessionId) {
        log.debug("Building instruction prompt for session={}", sessionId);

        StringBuilder sb = new StringBuilder();

        // 工具使用指南部分
        sb.append("## Tool Usage Guidelines\n\n");
        sb.append("- Always use the appropriate tool for the task at hand.\n");
        sb.append("- Read files before editing them to understand current content.\n");
        sb.append("- Prefer the Edit tool over Write for modifying existing files.\n");
        sb.append("- Use Glob to find files by name pattern, Grep to search content.\n");
        sb.append("- When running commands, prefer non-destructive approaches.\n");
        sb.append("- Think step-by-step: plan your approach before executing.\n\n");

        // 格式指令部分
        sb.append("## Format Instructions\n\n");
        sb.append("- Provide clear, concise responses.\n");
        sb.append("- Use code blocks with appropriate language tags.\n");
        sb.append("- Explain your reasoning before presenting results.\n");
        sb.append("- When reporting errors, include the full error message.\n");
        sb.append("- Structure multi-step answers with numbered steps.\n\n");

        // 会话上下文部分
        sb.append("## Session Context\n\n");
        sb.append("Session ID: ").append(sessionId).append("\n");
        sb.append("Follow the above guidelines throughout this session.\n");

        log.debug("Instruction prompt built successfully for session={}", sessionId);
        return sb.toString();
    }
}
