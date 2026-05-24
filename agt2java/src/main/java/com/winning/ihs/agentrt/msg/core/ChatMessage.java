package com.winning.ihs.agentrt.msg.core;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import java.util.List;

public class ChatMessage {

    private MessageInfo info;
    private List<MessagePart> parts;

    public ChatMessage() {
    }

    public ChatMessage(MessageInfo info, List<MessagePart> parts) {
        this.info = info;
        this.parts = parts;
    }

    public MessageInfo getInfo() {
        return info;
    }

    public void setInfo(MessageInfo info) {
        this.info = info;
    }

    public List<MessagePart> getParts() {
        return parts;
    }

    public void setParts(List<MessagePart> parts) {
        this.parts = parts;
    }

    public boolean hasCompleteReply() {
        if (info == null || info.getType() != MessageInfo.MessageType.ASSISTANT) return false;
        if (info.getFinish() == null) return false;
        return !info.getFinish().equals("tool-calls") && !info.getFinish().equals("unknown");
    }

    public static MessageBuilder builder() {
        return new MessageBuilder();
    }
}
