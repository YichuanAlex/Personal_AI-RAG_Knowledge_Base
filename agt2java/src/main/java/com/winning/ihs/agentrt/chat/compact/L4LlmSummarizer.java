package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.asset.builtin.CompactionAgent;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.msg.convert.MessageConverter;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * L4 LLM 摘要 — 使用 CompactionAgent 结构化 prompt 生成对话摘要。
 */
public class L4LlmSummarizer {

    private static final Logger log = LoggerFactory.getLogger(L4LlmSummarizer.class);

    public static final L4LlmSummarizer DEFAULT = new L4LlmSummarizer(L4LlmSummarizer::callCompactionAgent);

    @FunctionalInterface
    public interface SummarizeFn {
        String summarize(List<ChatMessage> messages);
    }

    private final SummarizeFn summarizeFn;

    public L4LlmSummarizer() {
        this(L4LlmSummarizer::callCompactionAgent);
    }

    L4LlmSummarizer(SummarizeFn summarizeFn) {
        this.summarizeFn = summarizeFn != null ? summarizeFn : L4LlmSummarizer::callCompactionAgent;
    }

    /**
     * 调用 CompactionAgent LLM 对消息列表生成摘要。
     *
     * @param messages 待摘要的消息（通常为前 summaryRatio 部分）
     * @return 摘要文本
     * @throws RuntimeException LLM 调用失败或返回空文本
     */
    public String summarize(List<ChatMessage> messages) {
        return summarizeFn.summarize(messages);
    }

    private static String callCompactionAgent(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            throw new IllegalArgumentException("No messages to summarize");
        }

        String systemPrompt = CompactionAgent.build().info().getPrompt();
        List<Message> aiMessages = new ArrayList<>();
        aiMessages.add(new SystemMessage(systemPrompt));
        aiMessages.addAll(MessageConverter.toModelMessages(messages));

        try {
            ChatModel chatModel = ChatModelFactory.INSTANCE.getDefaultChatModel();
            ChatResponse response = chatModel.call(new Prompt(aiMessages));
            if (response == null || response.getResult() == null
                    || response.getResult().getOutput() == null) {
                throw new IllegalStateException("Empty LLM response");
            }
            String text = response.getResult().getOutput().getText();
            if (text == null || text.isBlank()) {
                throw new IllegalStateException("Empty LLM summary text");
            }
            return text.trim();
        } catch (RuntimeException e) {
            log.warn("[L4] CompactionAgent LLM 摘要失败: {}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.warn("[L4] CompactionAgent LLM 摘要异常: {}", e.getMessage());
            throw new RuntimeException("L4 LLM summary failed", e);
        }
    }
}
