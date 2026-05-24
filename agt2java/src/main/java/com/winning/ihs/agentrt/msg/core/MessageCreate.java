package com.winning.ihs.agentrt.msg.core;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.token.TokenUsage;

import com.winning.ihs.agentrt.msg.token.CacheTokens;

import com.winning.ihs.agentrt.msg.error.MessageError;

import java.util.ArrayList;
import java.util.List;

// 消息 V2 工厂方法
public final class MessageCreate {

    private MessageCreate() {
    }

    public static ChatMessage createUserMessage(String sessionId, String content) {
        long now = System.currentTimeMillis();
        String msgId = "msg_" + System.nanoTime();
        return ChatMessage.builder()
                .info(MessageInfo.infoBuilder().type(ChatMsgType.USER).id(msgId).sessionId(sessionId)
                        .createdAt(now).updatedAt(now).build())
                .parts(List.of(MessagePart.builder().type(MsgPartType.TEXT)
                        .id("part_" + System.nanoTime()).sessionID(sessionId)
                        .messageID(msgId).text(content).build()))
                .build();
    }

    public static ChatMessage createUserMessage(String sessionId, String content, String directory) {
        ChatMessage msg = createUserMessage(sessionId, content);
        msg.getInfo().setDirectory(directory);
        return msg;
    }

    public static ChatMessage createAssistantMessage(String sessionId, String modelID, String providerID) {
        long now = System.currentTimeMillis();
        String msgId = "msg_" + System.nanoTime();
        return ChatMessage.builder()
                .info(MessageInfo.infoBuilder().type(ChatMsgType.ASSISTANT).id(msgId).sessionId(sessionId)
                        .createdAt(now).updatedAt(now).cost(0.0)
                        .tokens(TokenUsage.builder().input(0).output(0).reasoning(0)
                                .cache(CacheTokens.builder().read(0).write(0).build()).build())
                        .model(modelID).modelID(modelID).providerID(providerID).build())
                .parts(new ArrayList<>())
                .build();
    }

    public static ChatMessage createAssistantMessage(String sessionId, String modelID,
                                                     String providerID, String directory) {
        ChatMessage msg = createAssistantMessage(sessionId, modelID, providerID);
        msg.getInfo().setDirectory(directory);
        return msg;
    }

    public static Object fromError(Throwable e, String providerID) {
        return MessageError.fromError(e, providerID);
    }
}
