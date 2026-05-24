package com.winning.ihs.agentrt.chat.input;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;

/** 压缩任务输入类型 — 对应 TS LoopCompaction RunCompactionTaskInput */
public class CompactionTaskInput {
    public String sessionID;
    public MessageInfo lastUser;
    public List<ChatMessage> msgs;
    public MessagePart task;

    public CompactionTaskInput() { }

    public CompactionTaskInput(String sessionID) { this.sessionID = sessionID; }

    public String getSessionID() { return this.sessionID; }

    public void setSessionID(String sessionID) { this.sessionID = sessionID; }

    public MessageInfo getLastUser() { return this.lastUser; }

    public void setLastUser(MessageInfo lastUser) { this.lastUser = lastUser; }

    public List<ChatMessage> getMsgs() { return this.msgs; }

    public void setMsgs(List<ChatMessage> msgs) { this.msgs = msgs; }

    public MessagePart getTask() { return this.task; }

    public void setTask(MessagePart task) { this.task = task; }
}
