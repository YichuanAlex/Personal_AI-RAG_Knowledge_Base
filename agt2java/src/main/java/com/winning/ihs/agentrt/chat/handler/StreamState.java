package com.winning.ihs.agentrt.chat.handler;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** 流内部状态 — 记录推理是否已开始和当前推理 ID */
class StreamState {
    final AtomicBoolean reasoningStarted = new AtomicBoolean(false);
    final AtomicReference<String> currentReasoningId = new AtomicReference<>();
}
