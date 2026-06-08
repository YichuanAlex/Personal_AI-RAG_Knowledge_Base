package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
    * Post-Compact 恢复管道 — L4 摘要完成后自动执行恢复，补充丢失的关键上下文
 */
public class PostCompactRecovery {

    public RecoveryResult recover(RecoveryContext ctx, CompactionConfig.RecoveryConfig config,
                                  List<ChatMessage> compactedMessages) {
        if (ctx == null) { ctx = new RecoveryContext(); }
        if (config == null) { config = new CompactionConfig.RecoveryConfig(); }

        List<String> fileFragments = recoverFiles(ctx, config);
        String fileBlock = formatBlock("recovered_files", fileFragments);

        List<String> skillFragments = recoverSkills(ctx, config);
        String skillBlock = formatBlock("recovered_skills", skillFragments);

        String planFragment = recoverPlan(ctx);
        String planBlock = planFragment.isEmpty() ? "" : formatSingleBlock("recovered_plan", planFragment);

        List<String> memoryFragments = recoverMemories(ctx, config);
        String memoryBlock = formatBlock("memory_preload", memoryFragments);

        resetState(ctx);

        StringBuilder recoverySb = new StringBuilder();
        appendIfNonEmpty(recoverySb, fileBlock);
        appendIfNonEmpty(recoverySb, skillBlock);
        appendIfNonEmpty(recoverySb, planBlock);
        appendIfNonEmpty(recoverySb, memoryBlock);
        String recoveryBlock = recoverySb.toString().trim();

        List<ChatMessage> recoveredMessages = new ArrayList<>();
        if (compactedMessages != null) { recoveredMessages.addAll(compactedMessages); }

        return new RecoveryResult(recoveredMessages, recoveryBlock, true,
                fileBlock, skillBlock, planBlock, memoryFragments);
    }

    private List<String> recoverFiles(RecoveryContext ctx, CompactionConfig.RecoveryConfig config) {
        List<String> recentFiles = ctx.getRecentFiles();
        if (recentFiles == null || recentFiles.isEmpty()) { return new ArrayList<>(); }
        int maxFiles = config.getMaxFiles();
        List<String> selected = recentFiles.stream().limit(maxFiles).collect(Collectors.toList());
        List<String> capped = new ArrayList<>();
        for (String file : selected) {
            if (file != null && !file.isEmpty()) { capped.add(trimToTokenLimit(file, config.getFileMaxTokens())); }
        }
        return trimToBudget(capped, config.getFileTotalBudget());
    }

    private List<String> recoverSkills(RecoveryContext ctx, CompactionConfig.RecoveryConfig config) {
        List<String> skillNames = ctx.getActiveSkillNames();
        if (skillNames == null || skillNames.isEmpty()) { return new ArrayList<>(); }
        int maxSkills = config.getMaxSkills();
        List<String> selected = skillNames.stream().limit(maxSkills)
                .map(name -> "活跃 Skill: " + name).collect(Collectors.toList());
        List<String> capped = new ArrayList<>();
        for (String skill : selected) {
            if (skill != null && !skill.isEmpty()) { capped.add(trimToTokenLimit(skill, config.getSkillMaxTokens())); }
        }
        return trimToBudget(capped, config.getSkillTotalBudget());
    }

    private String recoverPlan(RecoveryContext ctx) {
        String currentPlan = ctx.getCurrentPlan();
        if (currentPlan == null || currentPlan.isEmpty()) { return ""; }
        return currentPlan;
    }

    private List<String> recoverMemories(RecoveryContext ctx, CompactionConfig.RecoveryConfig config) {
        List<String> predefinedMemories = ctx.getPredefinedMemories();
        if (predefinedMemories == null || predefinedMemories.isEmpty()) { return new ArrayList<>(); }
        int maxCount = config.getMemorySearchCount();
        return predefinedMemories.stream().limit(maxCount)
                .filter(m -> m != null && !m.isEmpty()).collect(Collectors.toList());
    }

    private void resetState(RecoveryContext ctx) { /* 当前阶段只做标记 */ }

    private String formatBlock(String tagName, List<String> fragments) {
        if (fragments == null || fragments.isEmpty()) { return ""; }
        StringBuilder sb = new StringBuilder();
        sb.append("<").append(tagName).append(">\n");
        sb.append(fragments.stream().collect(Collectors.joining("\n---\n")));
        sb.append("\n</").append(tagName).append(">");
        return sb.toString();
    }

    private String formatSingleBlock(String tagName, String content) {
        if (content == null || content.isEmpty()) { return ""; }
        return "<" + tagName + ">\n" + content + "\n</" + tagName + ">";
    }

    private void appendIfNonEmpty(StringBuilder sb, String block) {
        if (block != null && !block.isEmpty()) {
            if (sb.length() > 0) { sb.append("\n\n"); }
            sb.append(block);
        }
    }

    private int estimateTokens(List<String> fragments) {
        if (fragments == null || fragments.isEmpty()) { return 0; }
        int totalChars = 0;
        for (String fragment : fragments) { if (fragment != null) { totalChars += fragment.length(); } }
        return totalChars / 2;
    }

    private List<String> trimToBudget(List<String> fragments, int budget) {
        if (fragments == null || fragments.isEmpty() || budget <= 0) { return new ArrayList<>(); }
        List<String> result = new ArrayList<>();
        int usedTokens = 0;
        for (String fragment : fragments) {
            int fragmentTokens = estimateTokens(List.of(fragment));
            if (usedTokens + fragmentTokens > budget) { break; }
            result.add(fragment);
            usedTokens += fragmentTokens;
        }
        return result;
    }

    private String trimToTokenLimit(String text, int maxTokens) {
        if (text == null || text.isEmpty() || maxTokens <= 0) { return text != null ? text : ""; }
        int maxChars = maxTokens * 2;
        if (text.length() <= maxChars) { return text; }
        return text.substring(0, maxChars) + "...[截断]";
    }
}