package com.winning.ihs.agentrt.chat.dispatch;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;

/** Shell 消息构建结果 */
public class ShellMessage {
    public final MessageInfo userMsgInfo;
    public final MessageInfo assistantMsgInfo;
    public final MessagePart toolPart;
    public final String userMsgId;
    public final String callID;

    public ShellMessage(MessageInfo userMsgInfo, MessageInfo assistantMsgInfo,
                        MessagePart toolPart, String userMsgId, String callID) {
        this.userMsgInfo = userMsgInfo;
        this.assistantMsgInfo = assistantMsgInfo;
        this.toolPart = toolPart;
        this.userMsgId = userMsgId;
        this.callID = callID;
    }
}
