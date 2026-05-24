package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;
import org.springframework.ai.chat.metadata.Usage;

import java.util.List;

/** 流处理结果 — 含是否有工具调用、完整文本、工具调用 Part 列表和 Usage */
public record DispatchResult(
        boolean hasToolCalls,
        String fullText,
        List<MessagePart> toolCallParts,
        Usage usage) {}
