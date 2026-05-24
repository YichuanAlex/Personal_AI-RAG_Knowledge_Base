package com.winning.ihs.agentrt.chat.resolve;

import com.winning.ihs.agentrt.chat.input.CreateUserMessageInput;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.base.model.MessageInfo;

import java.util.List;;

import com.winning.ihs.agentrt.msg.core.ChatMessage;


/**
 * Create user message — mirrors TS session/prompt/msg/CreateUserMessage.ts 1:1.
 */
public class CreateUserMessage {

    /** 用户消息创建输入类型 — 对应 TS CreateUserMessageInput */

    public static ChatMessage createUserMessage(CreateUserMessageInput input) {
        ChatMessage msg = MessageCreate.createUserMessage(input.sessionID, input.content);
        MessageInfo info = msg.getInfo();
        if (input.agentName != null) {
            info.setAgent(input.agentName);
        }
        if (input.modelID != null) {
            info.setModelID(input.modelID);
            info.setModel(input.modelID);
        }
        if (input.providerID != null) {
            info.setProviderID(input.providerID);
        }
        return msg;
    }

    public static ChatMessage createUserMessage(String sessionId, String content) {
        return MessageCreate.createUserMessage(sessionId, content);
    }
}