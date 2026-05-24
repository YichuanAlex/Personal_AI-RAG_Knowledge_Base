package com.winning.ihs.agentrt.core.format;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.util.Map;


/**
 * 格式化器门面 — 对应 TS 端 agent/formater/Formater.ts。
 * 根据语言类型选择合适的格式化策略处理内容。
 */
public class Formater {
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(Formater.class);

    /** 根据语言类型使用合适的格式化器格式化内容 */
    public String format(String content, String language) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串

        try {
            // 尝试语言特定的格式化
            switch (language != null ? language.toLowerCase() : "") {
                case "json":  // JSON 格式化
                    return formatJson(content);
                case "xml":    // XML/HTML 直接透传
                case "html":
                    return content; // 基本透传
                default:      // 其他语言使用通用格式化
                    return formatGeneric(content, language);
            }
        } catch (Exception e) {
            // 格式化失败时返回原始内容
            log.warn("Format failed for language {}: {}", language, e.getMessage());
            return content;
        }
    }

    /** JSON 格式化 — 使用 Jackson ObjectMapper 美化输出 */
    private String formatJson(String content) {
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            Object obj = mapper.readValue(content, Object.class);  // 解析 JSON 内容
            return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(obj);  // 美化输出
        } catch (Exception e) {
            return content;
        }
    }

    /** 通用格式化 — 基础缩进规范化，去除行尾空白 */
    private String formatGeneric(String content, String language) {
        // 基础缩进规范化：逐行去除行尾空白
        String[] lines = content.split("\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            sb.append(line.stripTrailing()).append("\n");
        }
        return sb.toString();
    }
}
