package com.winning.ihs.agentrt.msg.core;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import java.util.List;

public class MessageBuilder {

    private MessageInfo info;
    private List<MessagePart> parts;

    public MessageBuilder info(MessageInfo info) {
        this.info = info;
        return this;
    }

    public MessageBuilder parts(List<MessagePart> parts) {
        this.parts = parts;
        return this;
    }

    public ChatMessage build() {
        return new ChatMessage(info, parts);
    }
}
