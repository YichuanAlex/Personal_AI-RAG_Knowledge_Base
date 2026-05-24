package com.winning.ihs.agentrt.chat.state;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** 会话状态条目 — 对应 TS PromptState StateItem { abort, callbacks } */
class PromptStateItem {
    final AtomicBoolean busy;
    final List<Consumer<ChatMessage>> callbacks;

    PromptStateItem(AtomicBoolean busy, List<Consumer<ChatMessage>> callbacks) {
        this.busy = busy;
        this.callbacks = callbacks;
    }
}
