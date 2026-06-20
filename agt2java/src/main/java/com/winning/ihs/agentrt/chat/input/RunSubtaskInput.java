package com.winning.ihs.agentrt.chat.input;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.asset.dgspace.WorkspaceRef;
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

    // ── 父请求上下文透传（默认 null，向后兼容；群组/分身委派时由调用方填充）──
    /** 父请求用户 id；子线程据此为分身成员解析 doppel scope。 */
    public String userId;
    /** 父请求 provider id。 */
    public String providerId;
    /** 父请求工作区 scope。 */
    public String workspaceScope;
    /** 分身成员实例 id（kind=avatar 时），供日志/绑定参考。 */
    public String avatarInstanceId;
    /** 预绑定的数字空间引用；为空时由子会话 agent 自行绑定。 */
    public WorkspaceRef dgSpaceRef;

    /**
     * 为 true 时父会话已有 TaskTool 触发的 tool part（LLM tool call），
     * LoopSubtask 只跑子会话，不再重复写入父会话消息/卡片。
     */
    public boolean managedByToolCall;

    public RunSubtaskInput() { }

    public RunSubtaskInput(String sessionID) { this.sessionID = sessionID; }

    public String getSessionID() { return this.sessionID; }

    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
}
