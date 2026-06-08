package com.winning.ihs.agentrt.core.format;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
    * Group 3 格式化器 — HTML、CSS、Markdown 格式化工具
    * 提供基础的规范化（去除行尾空白、规范化缩进）
 */
public class FormaterGroup3 {
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(FormaterGroup3.class);

    /** 格式化 HTML 内容 — 规范化标签和缩进 */
    public static String formatHtml(String content) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串
        try {
            // 规范化标签间空白为换行
            String normalized = content.replaceAll(">\\s+<", ">\n<");
            String[] lines = normalized.split("\n");
            StringBuilder sb = new StringBuilder();
            for (String line : lines) {
                sb.append(line.stripTrailing()).append("\n");
            }
            return sb.toString().stripTrailing() + "\n";
        } catch (Exception e) {
            log.warn("HTML format failed: {}", e.getMessage());
            return content;
        }
    }

    /** 格式化 CSS 内容 — 规范化空白和缩进 */
    public static String formatCss(String content) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串
        try {
            String[] lines = content.split("\n");
            StringBuilder sb = new StringBuilder();
            for (String line : lines) {
                sb.append(line.stripTrailing()).append("\n");
            }
            return sb.toString().stripTrailing() + "\n";
        } catch (Exception e) {
            log.warn("CSS format failed: {}", e.getMessage());
            return content;
        }
    }

    /** 格式化 Markdown 内容 — 规范化空白 */
    public static String formatMarkdown(String content) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串
        try {
            String[] lines = content.split("\n");
            StringBuilder sb = new StringBuilder();
            for (String line : lines) {
                sb.append(line.stripTrailing()).append("\n");
            }
            return sb.toString().stripTrailing() + "\n";
        } catch (Exception e) {
            log.warn("Markdown format failed: {}", e.getMessage());
            return content;
        }
    }
}