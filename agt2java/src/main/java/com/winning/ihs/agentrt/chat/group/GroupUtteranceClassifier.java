package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.List;

/** 无 slash/@ 时的纯文本话语分类（v0.6）。 */
public final class GroupUtteranceClassifier {

    private static final List<String> DIRECT_QA_ZH = List.of(
            "你有什么技能", "你会什么", "你能做什么", "你是谁", "什么技能", "有哪些技能", "擅长什么"
    );
    private static final List<String> OPEN_TOPIC_ZH = List.of(
            "讨论", "会商", "值不值得", "怎么看", "要不要", "议一议", "研判", "短线", "关注吗"
    );

    private GroupUtteranceClassifier() {}

    public static UtteranceKind classify(String text, String sessionId) {
        if (text == null || text.isBlank()) return UtteranceKind.NEUTRAL;

        if (GroupIntentDetector.detect(text) == GroupIntentDetector.Intent.EXECUTE) {
            return UtteranceKind.EXECUTE;
        }

        if (hasAssistantSpeech(sessionId) && !hasOpenTopicSignal(text)) {
            return UtteranceKind.CONTINUE;
        }

        if (hasOpenTopicSignal(text)) {
            return UtteranceKind.OPEN_TOPIC;
        }

        if (containsAny(text, DIRECT_QA_ZH)) {
            return UtteranceKind.DIRECT_QA;
        }

        if (GroupSeatTextResolver.hasNamingPattern(text)) {
            return UtteranceKind.DIRECT_TASK;
        }

        return UtteranceKind.NEUTRAL;
    }

    private static boolean hasOpenTopicSignal(String text) {
        return containsAny(text, OPEN_TOPIC_ZH);
    }

    private static boolean hasAssistantSpeech(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return false;
        try {
            List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
            if (msgs == null) return false;
            for (ChatMessage m : msgs) {
                if (m != null && m.getInfo() != null && m.getInfo().getMessageType() == ChatMsgType.ASSISTANT) {
                    String visible = collectVisibleText(m);
                    if (!visible.isBlank()) return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private static String collectVisibleText(ChatMessage message) {
        if (message.getParts() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (MessagePart part : message.getParts()) {
            if (part == null || part.getType() != MsgPartType.TEXT) continue;
            String text = part.getText();
            if (text != null && !text.isBlank()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(text.trim());
            }
        }
        return sb.toString();
    }

    private static boolean containsAny(String text, List<String> hints) {
        String lower = text.toLowerCase();
        for (String h : hints) {
            if (lower.contains(h.toLowerCase())) return true;
        }
        return false;
    }
}
