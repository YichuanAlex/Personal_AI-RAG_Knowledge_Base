package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * L4 链式压缩 — 从历史 COMPACT 摘要中提取「关键事实」段并合并到新摘要。
 */
public final class CompactFactExtractor {

    private static final Pattern FACT_SECTION_ZH = Pattern.compile(
            "(?is)(?:^|\\n)\\s*1\\.\\s*关键事实\\s*[—\\-:]\\s*(.*?)(?=\\n\\s*2\\.\\s*摘要|$)");
    private static final Pattern FACT_SECTION_EN = Pattern.compile(
            "(?is)(?:^|\\n)\\s*1\\.\\s*Key Facts\\s*[—\\-:]\\s*(.*?)(?=\\n\\s*2\\.\\s*Summary|$)");

    private CompactFactExtractor() {}

    public static boolean hasCompactPart(ChatMessage msg) {
        if (msg == null || msg.getParts() == null) {
            return false;
        }
        for (MessagePart part : msg.getParts()) {
            if (part.getType() == MsgPartType.COMPACT) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从 COMPACT 摘要文本提取「关键事实」段；提取失败时返回全文（宁多勿丢）。
     */
    public static String extractFactBlock(String compactText) {
        if (compactText == null || compactText.isBlank()) {
            return "";
        }
        Matcher zh = FACT_SECTION_ZH.matcher(compactText);
        if (zh.find()) {
            return zh.group(1).trim();
        }
        Matcher en = FACT_SECTION_EN.matcher(compactText);
        if (en.find()) {
            return en.group(1).trim();
        }
        if (compactText.contains("[历史关键事实]")) {
            int idx = compactText.indexOf("[历史关键事实]");
            String tail = compactText.substring(idx);
            int nextSection = tail.indexOf("\n\n");
            return (nextSection > 0 ? tail.substring(0, nextSection) : tail).trim();
        }
        return compactText.trim();
    }

    public static String extractCompactText(ChatMessage msg) {
        if (msg == null || msg.getParts() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (MessagePart part : msg.getParts()) {
            if (part.getType() == MsgPartType.COMPACT && part.getText() != null) {
                sb.append(part.getText());
            }
        }
        return sb.toString();
    }

    /**
     * 将历史事实段与原样并入新摘要，逐行去重并受 maxChars 上限保护（保留最早行）。
     */
    public static String mergeWithCarriedFacts(List<String> carriedFactBlocks, String newSummary, int maxChars) {
        if (carriedFactBlocks == null || carriedFactBlocks.isEmpty()) {
            return newSummary;
        }
        Set<String> seen = new LinkedHashSet<>();
        List<String> lines = new ArrayList<>();
        for (String block : carriedFactBlocks) {
            String factBlock = extractFactBlock(block);
            if (factBlock.isEmpty()) {
                continue;
            }
            for (String line : factBlock.split("\n")) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && seen.add(trimmed)) {
                    lines.add(trimmed);
                }
            }
        }
        if (lines.isEmpty()) {
            return newSummary;
        }

        StringBuilder carried = new StringBuilder("[历史关键事实]\n");
        for (String line : lines) {
            if (carried.length() + line.length() + 1 > maxChars) {
                break;
            }
            carried.append(line).append("\n");
        }

        if (newSummary == null || newSummary.isBlank()) {
            return carried.toString().trim();
        }
        return carried.toString().trim() + "\n\n" + newSummary.trim();
    }
}
