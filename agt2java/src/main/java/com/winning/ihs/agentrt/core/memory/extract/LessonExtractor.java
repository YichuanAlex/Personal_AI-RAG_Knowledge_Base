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

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 项目教训抽取器 — LLM 驱动
 */
public class LessonExtractor {
    private static final Logger log = LoggerFactory.getLogger(LessonExtractor.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String PROMPT = """
        你是一个记忆抽取器。从以下对话片段中提取「项目教训」。
        格式要求：「现象；原因；修正」，每条 ≤300 字。
        如果没有值得记录的教训，返回空数组。

        对话片段：
        %s

        只返回 JSON 数组，不要其他内容：[{ "content": "..." }]
        """;

    public List<Map<String, String>> extract(String messages, int maxEntries) {
        String prompt = String.format(PROMPT, messages);
        try {
            String response = callLlm(prompt);
            return parseJsonArray(response, maxEntries);
        } catch (Exception e) {
            log.warn("LessonExtractor failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private String callLlm(String prompt) {
        ChatModel chatModel = ChatModelFactory.INSTANCE.getDefaultChatModel();
        if (chatModel == null) {
            log.warn("LessonExtractor: no ChatModel available");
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
            if (json.startsWith("```")) {
                json = json.replaceAll("```json\\s*", "").replaceAll("```\\s*", "").trim();
            }
            List<Map<String, String>> results = MAPPER.readValue(json, new TypeReference<>() {});
            if (results.size() > maxEntries) {
                results = results.subList(0, maxEntries);
            }
            return results;
        } catch (Exception e) {
            log.warn("LessonExtractor JSON parse failed: {} — raw: {}", e.getMessage(), json.length() > 200 ? json.substring(0, 200) : json);
            return Collections.emptyList();
        }
    }
}
