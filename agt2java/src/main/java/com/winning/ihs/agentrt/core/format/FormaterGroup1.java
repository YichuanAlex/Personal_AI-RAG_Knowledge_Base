package com.winning.ihs.agentrt.core.format;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
    * Group 1 格式化器 — JSON 和 XML 格式化工具
 */
public class FormaterGroup1 {
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(FormaterGroup1.class);

    /** Jackson JSON 序列化器 */
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    /** 使用 Jackson ObjectMapper 格式化 JSON 内容 */
    public static String formatJson(String content) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串
        try {
            Object obj = JSON_MAPPER.readValue(content, Object.class);  // 解析 JSON 为对象
            return JSON_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(obj);  // 美化输出
        } catch (Exception e) {
            log.warn("JSON format failed: {}", e.getMessage());
            return content;
        }
    }

    /** 使用基于正则的规范化方式格式化 XML 内容 */
    public static String formatXml(String content) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串
        try {
            // 使用正则规范化 XML 缩进
            String normalized = content.replaceAll(">\\s+<", ">\n<");  // 压缩标签间空白为换行
            // 根据标签深度重新缩进
            StringBuilder sb = new StringBuilder();
            int depth = 0;  // 当前缩进深度
            String[] lines = normalized.split("\n");
            for (String line : lines) {
                String trimmed = line.strip();
                if (trimmed.isEmpty()) continue;  // 跳过空行
                // 结束标签先减深度
                if (trimmed.startsWith("</")) depth--;
                sb.append("  ".repeat(Math.max(0, depth))).append(trimmed).append("\n");  // 按深度缩进
                // 开始标签后增深度（排除结束标签、自闭合标签和 XML 声明）
                if (trimmed.startsWith("<") && !trimmed.startsWith("</") && !trimmed.endsWith("/>") && !trimmed.startsWith("<?")) depth++;
            }
            return sb.toString().stripTrailing();
        } catch (Exception e) {
            log.warn("XML format failed: {}", e.getMessage());
            return content;
        }
    }
}