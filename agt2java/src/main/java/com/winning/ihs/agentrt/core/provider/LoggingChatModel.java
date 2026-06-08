package com.winning.ihs.agentrt.core.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.stream.Collectors;

/**
    * ChatModel 装饰器 — 记录每次 LLM 调用的输入摘要和响应摘要
    * 由 logs.llm.chatModel 配置开关控制，默认关闭
 */
public class LoggingChatModel implements ChatModel {

    private static final Logger log = LoggerFactory.getLogger("llm.chatmodel");

    private final ChatModel delegate;

    public LoggingChatModel(ChatModel delegate) {
        this.delegate = delegate;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        String inputSummary = summarizeInput(prompt);
        long start = System.currentTimeMillis();
        log.info("[LLM-CALL] {}", inputSummary);

        ChatResponse response = delegate.call(prompt);

        long durationMs = System.currentTimeMillis() - start;
        String outputText = response.getResult() != null && response.getResult().getOutput() != null
                ? response.getResult().getOutput().getText() : "";
        int outputLen = outputText != null ? outputText.length() : 0;
        String tokens = response.getMetadata() != null && response.getMetadata().getUsage() != null
                ? response.getMetadata().getUsage().toString() : "N/A";

        log.info("[LLM-CALL-RES] outputLen={} tokens={} durationMs={}ms outputHead={}",
                outputLen, tokens, durationMs, truncate(outputText, 500));
        return response;
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        String inputSummary = summarizeInput(prompt);
        log.info("[LLM-CALL-STREAM] {}", inputSummary);
        return delegate.stream(prompt);
    }

    private String summarizeInput(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        int msgCount = messages != null ? messages.size() : 0;
        int totalLen = 0;
        String lastUserText = "";

        if (messages != null && !messages.isEmpty()) {
            for (Message msg : messages) {
                String text = msg.getText();
                if (text != null) totalLen += text.length();
                if (msg instanceof UserMessage && text != null && !text.isEmpty()) {
                    lastUserText = text;
                }
            }
            // 如果没有 UserMessage 或 UserMessage.getText() 为空，取最后一条消息的文本
            if (lastUserText.isEmpty()) {
                Message last = messages.get(messages.size() - 1);
                if (last.getText() != null && !last.getText().isEmpty()) {
                    lastUserText = last.getText();
                }
            }
        }

        String toolNames = "";

        if (prompt.getOptions() instanceof ToolCallingChatOptions options) {
            toolNames = options.getToolCallbacks() != null
                    ? options.getToolCallbacks().stream()
                    .map(cb -> cb.getToolDefinition().name())
                    .collect(Collectors.joining(","))
                    : "";
        }

        String modelId = prompt.getOptions() != null
                ? (prompt.getOptions() instanceof ToolCallingChatOptions opts ? opts.getModel() : "")
                : "";

        return "msgs=" + msgCount
                + " model=" + modelId
                + " tools=[" + toolNames + "]"
                + " inputLen=" + totalLen
                + " lastUserText=" + truncate(lastUserText, 200);
    }

    private String truncate(String text, int maxLen) {
        if (text == null) return "";
        if (text.length() <= maxLen) return text;
        return text.substring(0, maxLen) + "...(truncated)";
    }
}