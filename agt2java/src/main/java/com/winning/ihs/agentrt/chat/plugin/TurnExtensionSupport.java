package com.winning.ihs.agentrt.chat.plugin;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.List;

/** Turn 扩展共享辅助方法 */
public final class TurnExtensionSupport {

    private TurnExtensionSupport() {}

    public static void appendTextIfMissing(TurnContext ctx, String text) {
        if (ctx == null || text == null || text.isBlank()) {
            return;
        }
        ChatMessage assistant = ctx.processorCtx().getAssistantMessage();
        if (assistant == null) {
            return;
        }
        List<MessagePart> parts = assistant.getParts();
        if (parts != null) {
            for (MessagePart part : parts) {
                if (part != null
                        && part.getType() == MsgPartType.TEXT
                        && part.getText() != null
                        && !part.getText().isBlank()) {
                    return;
                }
            }
        }
        String sessionId = assistant.getInfo().getSessionId();
        String messageId = assistant.getInfo().getId();
        MessagePart summary = MessagePart.textPart(
                Identifier.ascending("part"), sessionId, messageId, text);
        MessageService.INSTANCE.updatePart(summary);
        ctx.processorCtx().emitPartUpdated(summary, null);
        assistant.getParts().add(summary);
    }
}
