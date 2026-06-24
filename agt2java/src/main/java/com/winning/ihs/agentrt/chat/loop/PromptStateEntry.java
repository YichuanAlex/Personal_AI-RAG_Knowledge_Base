package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** 会话状态条目 — 包含忙标记、嵌套深度和回调列表 */
public class PromptStateEntry {
    public final AtomicBoolean busy;
    /** 在 acquireMutex 排队等待互斥锁的线程数 — 用于 handoff 时跳过 idle/session.end */
    public final AtomicInteger queueWaiters = new AtomicInteger(0);
    public final List<Consumer<ChatMessage>> callbacks = new ArrayList<>();
    public volatile int depth; // 嵌套深度（0=顶层主会话）

    public PromptStateEntry(AtomicBoolean busy) { this.busy = busy; }
}
