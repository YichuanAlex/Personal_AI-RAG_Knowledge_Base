package com.winning.ihs.agentrt.chat.resolve;

import java.util.List;

import com.winning.ihs.agentrt.base.model.MessagePart;

/**
 * Resolve user parts — mirrors TS session/prompt/msg/ResolveUserParts.ts 1:1.
 */
public final class ResolveUserParts {

    private ResolveUserParts() { }

    public static List<MessagePart> resolveUserParts(String content, String sessionId, String messageId) {
        return List.of(MessagePart.textPart(
                "part_" + System.nanoTime(),
                sessionId,
                messageId,
                content
        ));
    }
}
