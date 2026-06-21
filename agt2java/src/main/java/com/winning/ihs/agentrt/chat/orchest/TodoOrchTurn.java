package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.chat.loop.LoopStateHelper;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.gurad.TodoTurnGuard;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/** 助手终态轮次判定（与 MainLoop / 前端 end-turn 对齐） */
final class TodoOrchTurn {

    private static final Logger log = LoggerFactory.getLogger(TodoOrchTurn.class);

    private final String messageId;
    private final String finish;
    private final String text;

    TodoOrchTurn(String messageId, String finish, String text) {
        this.messageId = messageId;
        this.finish = finish;
        this.text = text;
    }

    static TodoOrchTurn none() {
        return new TodoOrchTurn(null, null, "");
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

    static TodoOrchTurn assessTerminalTurn(String sessionId) {
        try {
            List<ChatMessage> messages = com.winning.ihs.agentrt.base.service.MessageService.INSTANCE
                    .getOrCreateSessionMessages(sessionId);
            if (messages == null || messages.isEmpty() || !LoopStateHelper.shouldStopForTerminalAssistant(messages)) {
                return none();
            }
            for (int i = messages.size() - 1; i >= 0; i--) {
                ChatMessage msg = messages.get(i);
                if (msg == null || msg.getInfo() == null) {
                    continue;
                }
                if (msg.getInfo().getMessageType() == ChatMsgType.ASSISTANT) {
                    return new TodoOrchTurn(
                            msg.getInfo().getId(),
                            msg.getInfo().getFinish(),
                            TodoTurnGuard.extractAssistantText(msg));
                }
            }
        } catch (Exception e) {
            log.debug("assessTerminalTurn failed for {}: {}", sessionId, e.getMessage());
        }
        return none();
    }

    /** 仅当 idle 对应 synthetic 编排执行轮（非 todo_add/plan 轮）时才推进 */
    static boolean isOrchestratorExecutionTurn(String sessionId, TodoOrchTurn turn) {
        if (turn.messageId() == null || turn.messageId().isBlank()) {
            return false;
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
                for (int j = i - 1; j >= 0; j--) {
                    ChatMessage prev = messages.get(j);
                    if (prev == null || prev.getInfo() == null) continue;
                    if (prev.getInfo().getMessageType() == ChatMsgType.USER) {
                        return isSyntheticExecutionUserMessage(prev);
                    }
                    if (prev.getInfo().getMessageType() == ChatMsgType.ASSISTANT) {
                        return false;
                    }
                }
                return false;
            }
        } catch (Exception e) {
            log.debug("isOrchestratorExecutionTurn failed for {}: {}", sessionId, e.getMessage());
        }
        return false;
    }

    private static boolean isSyntheticExecutionUserMessage(ChatMessage userMessage) {
        if (userMessage == null || userMessage.getParts() == null) {
            return false;
        }
        boolean synthetic = false;
        StringBuilder text = new StringBuilder();
        for (MessagePart part : userMessage.getParts()) {
            if (part == null) continue;
            if (Boolean.TRUE.equals(part.getSynthetic())) {
                synthetic = true;
            }
            if (part.getText() != null && !part.getText().isBlank()) {
                if (!text.isEmpty()) text.append('\n');
                text.append(part.getText().strip());
            }
        }
        return synthetic && TodoTurnGuard.isTodoExecutionPrompt(text.toString());
    }
}
