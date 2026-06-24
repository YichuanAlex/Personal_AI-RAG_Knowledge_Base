package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.chat.prompt.GroupMemberPromptBuilder;

/**
 * @ direct 席位输入 — 用户原话直通模型，意图约束走 extraSystemPrompt（不做消息拟合）。
 */
final class GroupDirectSeatPrompt {

    private GroupDirectSeatPrompt() {}

    /**
     * 有正文则原样返回；仅 @ 无正文时回退上一条真实用户消息。
     */
    static String resolveUserContent(String rawTopic, String sessionId) {
        String trimmed = rawTopic != null ? rawTopic.trim() : "";
        if (hasSubstantiveText(trimmed)) {
            return trimmed;
        }
        String fallback = GroupMemberPromptBuilder.resolveLatestUserTopic(sessionId);
        if (fallback != null && !fallback.isBlank()) {
            return fallback.trim();
        }
        return trimmed;
    }

    static String buildExtraSystemPrompt(
            UtteranceKind kind,
            GroupMember member,
            int seatCount,
            String sessionId) {
        StringBuilder sb = new StringBuilder();
        String name = member != null && member.getDisplayName() != null && !member.getDisplayName().isBlank()
                ? member.getDisplayName().trim()
                : (member != null && member.getId() != null ? member.getId() : "本席");

        sb.append("【群组 @ 点名】你以「").append(name).append("」身份作答。");
        if (seatCount > 1) {
            sb.append("用户同时点名了多名成员；只从本席视角回答，勿替其他成员作答。");
        }
        sb.append('\n');

        if (kind == UtteranceKind.DIRECT_QA) {
            sb.append("单席问答：直接列出本席实际可用的技能、连接器与工具；勿调用行情类 MCP，勿重做完整分析。");
        } else if (kind == UtteranceKind.DIRECT_REVIEW) {
            sb.append("单席点评：结合会话上文，从本席专业角度评价；勿重跑完整 MSPA/主线预测或全套技能流程。");
            String tail = GroupMemberPromptBuilder.readSessionTailPublic(sessionId);
            if (tail != null && !tail.isBlank()) {
                sb.append("\n\n【会话上文摘要】\n").append(tail.trim());
            }
        } else if (kind == UtteranceKind.DIRECT_TASK) {
            sb.append("请就用户议题完成所请求的分析；发言前可用只读工具取证。");
        } else {
            sb.append("请直接回应用户。");
        }

        return sb.toString().trim();
    }

    private static boolean hasSubstantiveText(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String withoutMentions = text.replaceAll("@\\S+", " ").replaceAll("\\s{2,}", " ").trim();
        return !withoutMentions.isBlank();
    }
}
