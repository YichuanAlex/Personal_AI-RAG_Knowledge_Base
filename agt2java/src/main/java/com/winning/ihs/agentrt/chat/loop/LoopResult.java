package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

/** 主循环结果 — 包含最终消息 */
public class LoopResult {
    public final ChatMessage message;

    public LoopResult(ChatMessage message) { this.message = message; }
}
