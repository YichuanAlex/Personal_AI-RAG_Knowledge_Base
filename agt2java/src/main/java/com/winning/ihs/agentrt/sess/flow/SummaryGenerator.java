package com.winning.ihs.agentrt.sess.flow;

import java.util.ArrayList;
import java.util.List;;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * Structural summary generator — extracts key information from messages
 * without AI processing. Mirrors TS compaction prompt logic.
 */
// 结构化摘要生成器，从消息中提取关键信息生成摘要（不使用 AI），对应 TS 侧的压缩提示逻辑
public class SummaryGenerator {

    private SummaryGenerator() { /* utility class */ }

    /**
     * Generate a structural summary from a list of messages.
     */
    // 从消息列表生成结构化摘要，提取用户问题、工具使用和关键结果
    public static String generateStructuralSummary(List<ChatMessage> messages) {
        StringBuilder summary = new StringBuilder();
        summary.append("[Compaction Summary]\n\n");
        summary.append("Previous conversation covered:\n\n");

        int userMsgCount = 0; // 用户消息计数
        List<String> toolsUsed = new ArrayList<>(); // 使用的工具列表
        List<String> keyOutcomes = new ArrayList<>(); // 关键结果列表

        for (ChatMessage msg : messages) {
            if (msg.getInfo().getMessageType() == ChatMsgType.USER) {
                userMsgCount++;
                for (MessagePart part : msg.getParts()) {
                    if (part.getType() == MsgPartType.TEXT && part.getText() != null) {
                        // 截取用户消息的第一行（最多100字符）作为关键结果
                        String firstLine = part.getText().split("\n")[0];
                        if (firstLine.length() > 100) firstLine = firstLine.substring(0, 100) + "...";
                        keyOutcomes.add("User asked: " + firstLine);
                    }
                }
            }
            if (msg.getInfo().getMessageType() == ChatMsgType.ASSISTANT) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getType() == MsgPartType.TOOL) {
                        toolsUsed.add(part.getTool());
                    }
                    if (part.getType() == MsgPartType.TEXT && part.getText() != null) {
                        // 截取用户消息的第一行（最多100字符）作为关键结果
                        String firstLine = part.getText().split("\n")[0];
                        if (firstLine.length() > 100) firstLine = firstLine.substring(0, 100) + "...";
                        keyOutcomes.add("Assistant: " + firstLine);
                    }
                }
            }
        }

        summary.append("- ").append(userMsgCount).append(" user messages\n");
        if (!toolsUsed.isEmpty()) {
            summary.append("- Tools used: ").append(String.join(", ", toolsUsed)).append("\n");
        }
        summary.append("\nKey outcomes:\n");
        for (String outcome : keyOutcomes.stream().limit(10).toList()) {
            summary.append("- ").append(outcome).append("\n");
        }

        return summary.toString();
    }
}