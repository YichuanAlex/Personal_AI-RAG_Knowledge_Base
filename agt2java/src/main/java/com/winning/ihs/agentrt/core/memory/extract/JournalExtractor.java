package com.winning.ihs.agentrt.core.memory.extract;

import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.messages.UserMessage;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 项目流水抽取器 — LLM 驱动
 */
public class JournalExtractor {
    private static final Logger log = LoggerFactory.getLogger(JournalExtractor.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String PROMPT = """
        你是一个记忆抽取器。从以下对话片段中提取「项目流水」。
        格式要求：「%s：一句事实」，每条 ≤300 字。
        只记录有项目意义的决策、进展、技术变更。
        如果没有值得记录的流水，返回空数组。

        对话片段：
        %s

        只返回 JSON 数组，不要其他内容：[{ "content": "..." }]
        """;

    public List<Map<String, String>> extract(String messages, int maxEntries) {
        String today = LocalDate.now().toString();
        String prompt = String.format(PROMPT, today, messages);
        try {
            String response = callLlm(prompt);
            return parseJsonArray(response, maxEntries);
        } catch (Exception e) {
            log.warn("JournalExtractor failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private String callLlm(String prompt) {
        ChatModel chatModel = ChatModelFactory.INSTANCE.getDefaultChatModel();
        if (chatModel == null) {
            log.warn("JournalExtractor: no ChatModel available");
            return "[]";
        }
        ChatResponse response = chatModel.call(new Prompt(List.of(new UserMessage(prompt))));
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return "[]";
        }
        String text = response.getResult().getOutput().getText();
        return text != null ? text.trim() : "[]";
    }

    private List<Map<String, String>> parseJsonArray(String json, int maxEntries) {
        if (json == null || json.isBlank() || "[]".equals(json)) return Collections.emptyList();
        try {
            // 清理可能的 markdown 代码块包裹
            if (json.startsWith("```")) {
                json = json.replaceAll("```json\\s*", "").replaceAll("```\\s*", "").trim();
            }
            List<Map<String, String>> results = MAPPER.readValue(json, new TypeReference<>() {});
            if (results.size() > maxEntries) {
                results = results.subList(0, maxEntries);
            }
            return results;
        } catch (Exception e) {
            log.warn("JournalExtractor JSON parse failed: {} — raw: {}", e.getMessage(), json.length() > 200 ? json.substring(0, 200) : json);
            return Collections.emptyList();
        }
    }
}
