package com.winning.ihs.agentrt.chat.dispatch;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;

/** Shell 执行结果 — 对应 TS PromptShell 返回类型 { info, parts } */
public class ShellResult {
    private MessageInfo info;
    private List<MessagePart> parts;

    public ShellResult() { }

    public ShellResult(MessageInfo info, List<MessagePart> parts) {
        this.info = info;
        this.parts = parts;
    }

    public MessageInfo getInfo() { return info; }

    public void setInfo(MessageInfo info) { this.info = info; }

    public List<MessagePart> getParts() { return parts; }

    public void setParts(List<MessagePart> parts) { this.parts = parts; }

    public ChatMessage toMessage() {
        return ChatMessage.builder()
                .info(info)
                .parts(parts)
                .build();
    }
}
