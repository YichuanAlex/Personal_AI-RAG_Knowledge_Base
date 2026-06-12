package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.List;

/**
 * 文本折叠工具 — L5 紧急降级与 USER 消息保底共用 head/tail 折叠口径。
 */
public final class CompactFoldUtil {

    private static final String FOLD_TEMPLATE = "[已折叠: 原文 %d 字符]";

    private CompactFoldUtil() {}

    /**
     * 超过 threshold 时折叠为 head + 标记 + tail，否则原样返回。
     */
    public static String foldWithHeadTail(String content, int threshold, int keepHead, int keepTail) {
        if (content == null || content.length() <= threshold) {
            return content;
        }
        String marker = String.format(FOLD_TEMPLATE, content.length());
        if (content.length() <= keepHead + keepTail) {
            return marker;
        }
        String head = content.substring(0, keepHead);
        String tail = content.substring(content.length() - keepTail);
        return head + "\n" + marker + "\n" + tail;
    }

    /**
     * 复制 USER 消息并在必要时折叠 TEXT part，不修改原始消息对象。
     */
    public static ChatMessage foldUserMessageIfNeeded(ChatMessage user, int foldThreshold,
                                                      int keepHead, int keepTail) {
        if (user == null || user.getParts() == null || user.getParts().isEmpty()) {
            return user;
        }
        List<MessagePart> newParts = new ArrayList<>(user.getParts().size());
        boolean modified = false;
        for (MessagePart part : user.getParts()) {
            if (part.getType() == MsgPartType.TEXT && part.getText() != null
                    && part.getText().length() > foldThreshold) {
                MessagePart folded = MessagePart.builder()
                        .type(MsgPartType.TEXT)
                        .id(part.getId())
                        .sessionID(part.getSessionID())
                        .messageID(part.getMessageID())
                        .text(foldWithHeadTail(part.getText(), foldThreshold, keepHead, keepTail))
                        .synthetic(true)
                        .build();
                newParts.add(folded);
                modified = true;
            } else {
                newParts.add(part);
            }
        }
        return modified ? new ChatMessage(user.getInfo(), newParts) : user;
    }

    public static boolean isUserMessage(ChatMessage msg) {
        return msg.getInfo() != null
                && msg.getInfo().getType() == MessageInfo.MessageType.USER;
    }
}
