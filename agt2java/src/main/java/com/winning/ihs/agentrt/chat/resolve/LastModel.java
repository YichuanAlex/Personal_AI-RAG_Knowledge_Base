package com.winning.ihs.agentrt.chat.resolve;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.util.List;
import java.util.Map;;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;


/**
 * Resolve last model used in session — mirrors TS session/prompt/core/LastModel.ts 1:1.
 *
 * TS LastModel.lastModel(sessionID):
 * 1. Iterate forward through MessageV2.stream(sessionID)
 * 2. Return the first user message's info.model (providerID + modelID)
 * 3. Fall back to Provider.defaultModel() if no model found
 *
 * Used by CreateUserMessage and shell scenarios where no explicit model is provided.
 *
 * Java adaptation: scans the session's message history for the most recent user
 * message with a model field. Falls back to the default model from config.
 */
public class LastModel {

    private static final Logger log = LoggerFactory.getLogger(LastModel.class);

    /** 模型信息结果 — 对应 TS Provider.Model 类型 */


    /**
     * Get the last model used in a session — mirrors TS LastModel.lastModel(sessionID).
     *
     * Scans messages for the first user message with a model field.
     * Falls back to default model from config if none found.
     *
     * @param messages Session messages (in chronological order)
     * @return ModelInfo with providerID and modelID
     */
    public static ModelInfo lastModel(List<ChatMessage> messages) {
        if (messages != null) {
            // Iterate forward — mirrors TS MessageV2.stream forward iteration
            for (ChatMessage msg : messages) {
                if (msg.getInfo().getMessageType() == ChatMsgType.USER
                        && msg.getInfo().getModelID() != null) {
                    return ModelInfo.builder()
                            .providerID(msg.getInfo().getProviderID())
                            .modelID(msg.getInfo().getModelID())
                            .build();
                }
            }
        }

        // Fall back to default — mirrors TS Provider.defaultModel()
        log.info("no model found in messages, using default");
        return ModelInfo.builder()
                .providerID("openai")
                .modelID("glm-5.1") // mirrors TS Provider.defaultModel fallback
                .build();
    }
}