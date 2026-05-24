package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** 会话状态条目 — 包含忙标记和回调列表 */
public class PromptStateEntry {
    public final AtomicBoolean busy;
    public final List<Consumer<ChatMessage>> callbacks = new ArrayList<>();

    public PromptStateEntry(AtomicBoolean busy) { this.busy = busy; }
}
