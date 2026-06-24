package com.winning.ihs.agentrt.asset.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;
import java.util.Map;

/**
 * Agent generator — mirrors TS agent/agents/AgentGenerator.ts 1:1.
 *
 * TS AgentGenerator.generate() creates new agent configurations via LLM,
 * used for dynamic agent creation based on user descriptions.
 *
 * Java adaptation: uses ChatModel to generate agent config from description.
 */
public class AgentGenerator {

    public AgentGenerator() { INSTANCE = this; } // 构造时设置全局单例
    public static volatile AgentGenerator INSTANCE; // 全局单例实例
    private static final Logger log = LoggerFactory.getLogger(AgentGenerator.class); // 日志记录器


    /** 通过 LLM 生成智能体配置 — 对应 TS AgentGenerator.generate()
     * @param description 期望的智能体行为描述
     * @return 生成的 AgentInfo，失败时回退到默认配置 */
    public AgentInfo generate(String description) {
        try {
            ChatModel chatModel = ChatModelFactory.INSTANCE.getDefaultChatModel(); // 获取默认聊天模型
            String promptText = "Based on the following description, generate an agent configuration. " + // 组装提示词文本
                    "Return only a JSON object with fields: name, mode, prompt, description.\n\n" +
                    "Description: " + description;

            ChatResponse response = chatModel.call(new Prompt(List.of( // 调用 LLM 生成智能体配置
                    new SystemMessage("You are an agent configuration assistant. Generate appropriate agent settings from descriptions."), // 系统消息
                    new UserMessage(promptText) // 用户消息
            )));

            String result = response.getResult().getOutput().getText(); // 获取 LLM 响应文本
            log.info("AgentGenerator LLM response: {}", result);

            // 解析 LLM 响应提取字段 — 提取失败时使用默认值
            String name = extractJsonField(result, "name", "generated_" + System.currentTimeMillis()); // 提取智能体名称
            String mode = extractJsonField(result, "mode", "subagent"); // 提取运行模式
            String prompt = extractJsonField(result, "prompt", "You are a specialized agent. " + description); // 提取提示词

            return AgentInfo.builder()
                    .name(name)
                    .description(description)
                    .mode(mode)
                    .prompt(prompt)
                    .options(Map.of())
                    .build();
        } catch (Exception e) { // LLM 调用失败时回退到默认配置
            log.warn("AgentGenerator LLM failed, using defaults: {}", e.getMessage());
            return AgentInfo.builder()
                    .name("generated_" + System.currentTimeMillis())
                    .description(description)
                    .mode("subagent")
                    .prompt("You are a specialized agent. " + description)
                    .options(Map.of())
                    .build();
        }
    }

    /** 从 JSON 字符串中提取指定字段值，提取失败时返回默认值 */
    private String extractJsonField(String json, String field, String defaultValue) {
        String pattern = "\"" + field + "\"\\s*:\\s*\"([^\"]+)\"";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(pattern).matcher(json);
        if (m.find()) {
            return m.group(1).replace("\\n", "\n");
        }
        return defaultValue;
    }
}