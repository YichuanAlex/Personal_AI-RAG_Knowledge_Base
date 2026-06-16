package com.winning.ihs.agentrt.core.gurad;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * ChatBI 输出守卫清洗器 — 对应 TS 端 ont-tian/plugins/guard/sanitizer.ts。
 *
 * 在展示给用户之前清洗 LLM 输出文本：
 * 1. 剔除 Markdown 表格前的前言（第一个非空行必须是管道符）
 * 2. 保留"未查到数据。"开头
 * 3. 将"未查到数据"前的垃圾内容移除，以"未查到数据"开头
 */
public class OutputGuardSanitizer implements AgentGuard {

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(OutputGuardSanitizer.class);

    public static final OutputGuardSanitizer INSTANCE = new OutputGuardSanitizer();

    @Override
    public String guardId() {
        return "chatbi-output";
    }

    /**
     * 清洗最终文本输出 — 对应 TS 端 ChatbiOutputGuardSanitizer.sanitizeFinalText(text)。
     *
     * 规则：
     * - 如果文本包含 Markdown 表格（以 | 开头的行），剔除表格之前的所有内容
     * - 如果文本 trim 后以"未查到数据。"开头，保留该内容
     * - 如果"未查到数据。"出现在文本中间，截取其之后的内容作为起始
     *
     * @param text 原始 LLM 输出文本
     * @return 清洗后的文本
     */
    public static String sanitizeFinalText(String text) {
        if (text == null || text.isEmpty()) return text;  // 空文本直接返回

        // 规则1：如果包含 Markdown 表格，剔除表格行之前的所有前言
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            // 查找第一个 Markdown 表格行（以 | 开头和结尾）
            if (trimmed.startsWith("|") && trimmed.endsWith("|")) {
                // 从表格行开始拼接后续所有行
                StringBuilder sb = new StringBuilder();
                for (int j = i; j < lines.length; j++) {
                    if (j > i) sb.append("\n");
                    sb.append(lines[j]);
                }
                return sb.toString();
            }
        }

        // 规则2：如果文本 trim 后以"未查到数据。"开头，保留该内容
        String trimmed = text.trim();
        if (trimmed.startsWith("未查到数据。")) {
            return trimmed;  // 直接返回 trim 后的文本
        }

        // 规则3：如果"未查到数据。"出现在文本中间，截取其之后的内容
        int idx = text.indexOf("未查到数据。");
        if (idx >= 0) {
            return text.substring(idx).trim();  // 从"未查到数据。"位置截取并 trim
        }

        return text;
    }
}