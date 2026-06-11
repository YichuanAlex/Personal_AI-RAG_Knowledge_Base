package com.winning.ihs.agentrt.chat.input;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;

/** 子任务输入类型 — 对应 TS LoopSubtask RunSubtaskInput */
public class RunSubtaskInput {
    public String sessionID;
    public MessageInfo lastUser;
    public MessagePart task;
    public String modelID;
    public String providerID;
    public List<ChatMessage> msgs;
    public int depth; // 当前嵌套深度（0=顶层）
    public String childSessionId; // 预设的子会话 ID（由 TaskTool 生成，用于前端导航）

    public RunSubtaskInput() { }

    public RunSubtaskInput(String sessionID) { this.sessionID = sessionID; }

    public String getSessionID() { return this.sessionID; }

    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
}
