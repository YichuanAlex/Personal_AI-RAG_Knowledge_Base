package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.chat.loop.LoopStateHelper;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

/** 群组 direct 编排席位轮次判定 */
final class GroupOrchTurn {

    private static final Logger log = LoggerFactory.getLogger(GroupOrchTurn.class);
    static final String ORCH_USER_META_KIND = "group.direct_orch";

    private final String messageId;
    private final String finish;
    private final String text;

    GroupOrchTurn(String messageId, String finish, String text) {
        this.messageId = messageId;
        this.finish = finish;
        this.text = text;
    }

    static GroupOrchTurn none() {
        return new GroupOrchTurn(null, null, "");
    }

    String messageId() {
        return messageId;
    }

    String finish() {
        return finish;
    }

    String text() {
        return text;
    }

    boolean terminal() {
        return finish != null && !finish.isBlank()
                && LoopStateHelper.isTerminalAssistantFinish(finish);
    }

    static GroupOrchTurn assessTerminalTurn(String sessionId) {
        try {
            List<ChatMessage> messages = com.winning.ihs.agentrt.base.service.MessageService.INSTANCE
                    .getOrCreateSessionMessages(sessionId);
            if (messages == null || messages.isEmpty() || !LoopStateHelper.shouldStopForTerminalAssistant(messages)) {
                return none();
            }
            for (int i = messages.size() - 1; i >= 0; i--) {
                ChatMessage msg = messages.get(i);
                if (msg == null || msg.getInfo() == null) continue;
                if (msg.getInfo().getMessageType() == ChatMsgType.ASSISTANT) {
                    return new GroupOrchTurn(
                            msg.getInfo().getId(),
                            msg.getInfo().getFinish(),
                            extractAssistantText(msg));
                }
            }
        } catch (Exception e) {
            log.debug("assessTerminalTurn failed for {}: {}", sessionId, e.getMessage());
        }
        return none();
    }

    /** 仅当 idle 对应群组 direct 编排 synthetic 席位轮时才推进 */
    static boolean isGroupOrchSeatTurn(String sessionId, GroupOrchTurn turn) {
        if (turn.messageId() == null || turn.messageId().isBlank()) {
            return false;
        }
        GroupSpeechContext.Speech speech = GroupSpeechContext.get(sessionId);
        if (speech != null) {
            return true;
        }
        try {
            List<ChatMessage> messages = com.winning.ihs.agentrt.base.service.MessageService.INSTANCE
                    .getOrCreateSessionMessages(sessionId);
            if (messages == null || messages.isEmpty()) {
                return false;
            }
            for (int i = messages.size() - 1; i >= 0; i--) {
                ChatMessage msg = messages.get(i);
                if (msg == null || msg.getInfo() == null) continue;
                if (!turn.messageId().equals(msg.getInfo().getId())) continue;
                if (msg.getInfo().getMessageType() != ChatMsgType.ASSISTANT) {
                    return false;
                }
                if (GroupOrch.isRunning(sessionId)
                        && GroupOrch.forSession(sessionId).activeSeatMatchesAgent(msg.getInfo().getAgent())) {
                    return true;
                }
                for (int j = i - 1; j >= 0; j--) {
                    ChatMessage prev = messages.get(j);
                    if (prev == null || prev.getInfo() == null) continue;
                    if (prev.getInfo().getMessageType() == ChatMsgType.USER) {
                        return isOrchSyntheticUserMessage(prev);
                    }
                    if (prev.getInfo().getMessageType() == ChatMsgType.ASSISTANT) {
                        return false;
                    }
                }
                return false;
            }
        } catch (Exception e) {
            log.debug("isGroupOrchSeatTurn failed for {}: {}", sessionId, e.getMessage());
        }
        return false;
    }

    private static boolean isOrchSyntheticUserMessage(ChatMessage userMessage) {
        if (userMessage == null || userMessage.getParts() == null) {
            return false;
        }
        boolean synthetic = false;
        for (MessagePart part : userMessage.getParts()) {
            if (part == null) continue;
            if (Boolean.TRUE.equals(part.getSynthetic())) {
                synthetic = true;
            }
            Object rawMeta = part.getMetadata();
            if (rawMeta instanceof Map<?, ?> meta
                    && ORCH_USER_META_KIND.equals(String.valueOf(meta.get("kind")))) {
                return true;
            }
        }
        return synthetic && GroupSpeechContext.get(userMessage.getInfo().getSessionId()) != null;
    }

    private static String extractAssistantText(ChatMessage message) {
        if (message == null || message.getParts() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (MessagePart part : message.getParts()) {
            if (part != null && part.getText() != null && !part.getText().isBlank()) {
                if (!sb.isEmpty()) sb.append('\n');
                sb.append(part.getText().strip());
            }
        }
        return sb.toString();
    }
}
