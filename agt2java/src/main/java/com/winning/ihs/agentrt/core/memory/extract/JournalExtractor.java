package com.winning.ihs.agentrt.core.memory.extract;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 项目流水抽取器 — LLM 驱动
 */
public class JournalExtractor {
    private static final Logger log = LoggerFactory.getLogger(JournalExtractor.class);

    private static final String PROMPT = """
        你是一个记忆抽取器。从以下对话片段中提取「项目流水」。
        格式要求：「%s：一句事实」，每条 ≤300 字。
        只记录有项目意义的决策、进展、技术变更。
        如果没有值得记录的流水，返回空数组。

        对话片段：
        %s

        返回 JSON：[{ "content": "..." }]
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
        // TODO: 委托给现有的 LLM 调用基础设施
        return "[]";
    }

    private List<Map<String, String>> parseJsonArray(String json, int maxEntries) {
        // TODO: JSON 解析
        return Collections.emptyList();
    }
}
