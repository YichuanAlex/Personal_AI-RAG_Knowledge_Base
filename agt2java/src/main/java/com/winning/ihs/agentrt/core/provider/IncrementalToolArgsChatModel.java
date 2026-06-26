package com.winning.ihs.agentrt.core.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import reactor.core.publisher.Flux;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

/**
 * 在 OpenAI 兼容流式 tool-call 场景下，将递增 arguments 下发给 {@code StreamDispatch}，
 * 避免默认 {@link OpenAiChatModel} 仅在流结束时才暴露完整 tool 参数。
 */
public final class IncrementalToolArgsChatModel implements ChatModel {

    private static final Logger log = LoggerFactory.getLogger(IncrementalToolArgsChatModel.class);

    private final OpenAiChatModel delegate;

    public IncrementalToolArgsChatModel(OpenAiChatModel delegate) {
        this.delegate = delegate;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        return delegate.call(prompt);
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        if (!AgentRTProp.INSTANCE.getStability().isIncrementalToolArgs()) {
            return delegate.stream(prompt);
        }
        if (!hasToolCallbacks(prompt)) {
            return delegate.stream(prompt);
        }
        try {
            return OpenAiIncrementalToolArgsStream.stream(delegate, prompt);
        } catch (Exception e) {
            log.warn("Incremental tool-args stream unavailable, fallback to default OpenAiChatModel.stream: {}",
                    e.getMessage());
            return delegate.stream(prompt);
        }
    }

    @Override
    public ChatOptions getDefaultOptions() {
        return delegate.getDefaultOptions();
    }

    private static boolean hasToolCallbacks(Prompt prompt) {
        if (prompt.getOptions() instanceof ToolCallingChatOptions opts) {
            return opts.getToolCallbacks() != null && !opts.getToolCallbacks().isEmpty();
        }
        return false;
    }
}
