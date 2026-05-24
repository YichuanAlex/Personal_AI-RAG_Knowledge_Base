package com.winning.ihs.agentrt.chat.input;

import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;

/** 处理输入 — 捆绑流处理所需的所有数据 */
public class SessionProcessInput {
    public ProcessorContext ctx;
    public List<Message> aiMessages;
    public List<ToolCallback> toolCallbacks;
    public ChatModel chatModel;
    public String modelId;
    public String sessionId;

    public SessionProcessInput() {}

    public SessionProcessInput(ProcessorContext ctx,
                               List<Message> aiMessages,
                               List<ToolCallback> toolCallbacks,
                               ChatModel chatModel,
                               String modelId,
                               String sessionId) {
        this.ctx = ctx;
        this.aiMessages = aiMessages;
        this.toolCallbacks = toolCallbacks;
        this.chatModel = chatModel;
        this.modelId = modelId;
        this.sessionId = sessionId;
    }
}
