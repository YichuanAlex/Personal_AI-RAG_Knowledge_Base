package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.loop.AbortControl;
import com.winning.ihs.agentrt.chat.loop.MainLoopRunner;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.msg.token.CacheTokens;
import com.winning.ihs.agentrt.msg.token.TokenUsage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.messages.AssistantMessage;
import reactor.core.publisher.Flux;
import java.util.ArrayList;
import java.util.List;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import com.winning.ihs.agentrt.base.model.MessagePart;
/**
    * 流式响应分发器 — 处理 LLM 流式输出中的推理、文本、工具调用等事件
    * 核心流程：接收 ChatResponse Flux，逐块解析 reasoning/text/toolCall
    * 通过 ProcessorContext 推送 SSE 事件，最终汇总返回 Result
 */
public class StreamDispatch {
    /**
        * 分发 LLM 流式响应 — 主入口方法
        * @param flux ChatResponse 流
        * @param ctx  处理上下文
        * @return 流处理结果
     */
    public DispatchResult dispatch(Flux<ChatResponse> flux, ProcessorContext ctx) {
        String sessionID = ctx.getSessionID(); // 会话 ID
        String messageID = ctx.getAssistantMessage().getInfo().getId(); // 消息 ID
        // 创建 step-start Part 并推送（统一经 StepHandler）
        StepStartHandler.handleStartStep(ctx);
        StringBuilder textAccumulator = new StringBuilder(); // 文本累积器
        AtomicReference<MessagePart> currentTextPartRef = new AtomicReference<>(); // 当前文本 Part 引用
        AtomicBoolean textStartedRef = new AtomicBoolean(false); // 文本是否已开始
        AtomicReference<TokenUsage> lastTokenUsageRef = new AtomicReference<>(); // 最后一次 token 用量
        StreamState state = new StreamState(); // 流内部状态
        Flux<Long> abortSignal = Flux.interval(Duration.ofMillis(100))
                .filter(i -> MainLoopRunner.isAbortRequested(sessionID))
                .take(1);
        Flux<ChatResponse> guardedFlux = flux.takeUntilOther(abortSignal);
        // 遍历流中的每个 chunk
        guardedFlux.toStream().forEach(chunk -> {
            if (MainLoopRunner.isAbortRequested(sessionID)) return; // 已中止则跳过
            if (chunk == null || chunk.getResult() == null) return; // 空 chunk 跳过
            AssistantMessage msg = chunk.getResult().getOutput(); // 获取 assistant 消息
            String text = msg.getText(); // 文本内容
            // 处理推理（thinking）块
            ReasonChunkHandler.handleChunk(msg, state, ctx);
            // 处理工具调用块
            ToolChunkHandler.handleChunk(msg, ctx, textAccumulator, textStartedRef, currentTextPartRef, sessionID, messageID);
            // 处理文本块
            TextChunkHandler.handleChunk(text, ctx, textAccumulator, textStartedRef, currentTextPartRef);
            UsageExtractor.capture(chunk, lastTokenUsageRef);
        });
        // 流结束后，如果推理仍在进行，强制结束
        ReasonChunkHandler.finalizeIfOpen(state, ctx);
        ToolChunkHandler.finalizeOpenToolCalls(ctx, sessionID, messageID);
        IncrementalWriteFlusher.clearSession(sessionID);
        // 最终汇总流结果
        return finalizeStream(ctx, textAccumulator, currentTextPartRef, lastTokenUsageRef);
    }
    /** 流结束汇总 — 收集工具调用、文本、Usage，创建 step-finish Part，更新消息 info */
    private DispatchResult finalizeStream(ProcessorContext ctx, StringBuilder textAccumulator,
                                          AtomicReference<MessagePart> currentTextPartRef,
                                          AtomicReference<TokenUsage> lastTokenUsageRef) {
        String fullText = textAccumulator.toString().trim();
        List<MessagePart> completedToolParts = new ArrayList<>();
        for (MessagePart tp : ctx.getToolcalls().values()) {
            completedToolParts.add(tp);
            if (!ctx.getAssistantMessage().getParts().contains(tp)) { ctx.getAssistantMessage().getParts().add(tp); }
        }
        boolean hasToolCalls = !completedToolParts.isEmpty();
        boolean aborted = MainLoopRunner.isAbortRequested(ctx.getSessionID());
        if (aborted) {
            AbortControl.logAbort(ctx.getSessionID(), "stream_finalize");
        }
        MessagePart currentTextPart = currentTextPartRef.get();
        if (currentTextPart != null) {
            String textToSave = !fullText.isEmpty()
                    ? fullText
                    : (currentTextPart.getText() != null ? currentTextPart.getText().stripTrailing() : "");
            if (!textToSave.isEmpty()) {
                currentTextPart.setText(textToSave);
                if (currentTextPart.getStartTime() == null) {
                    currentTextPart.setStartTime(System.currentTimeMillis());
                }
                if (currentTextPart.getEndTime() == null) {
                    currentTextPart.setEndTime(System.currentTimeMillis());
                }
                TextSegmentMarking.mark(
                        currentTextPart,
                        PostSurfaceReplyContext.resolveStreamSegment(currentTextPart, aborted, hasToolCalls));
                persistPart(currentTextPart);
                ctx.emitPartUpdated(currentTextPart, null);
                if (!ctx.getAssistantMessage().getParts().contains(currentTextPart)) {
                    ctx.getAssistantMessage().getParts().add(currentTextPart);
                }
            }
        }
        String finishReason = hasToolCalls ? "tool-calls" : "end-turn";
        TokenUsage tokenUsage = lastTokenUsageRef.get();
        if (tokenUsage == null) {
            tokenUsage = TokenUsage.builder().input(0).output(0).reasoning(0)
                    .cache(CacheTokens.builder().read(0).write(0).build()).build();
        }
        Usage usageForResult = tokenUsage.getInput() > 0 || tokenUsage.getOutput() > 0
                ? new org.springframework.ai.chat.metadata.DefaultUsage(
                tokenUsage.getInput(), tokenUsage.getOutput())
                : null;
        StepFinishHandler.handle(finishReason, tokenUsage, ctx);
        return new DispatchResult(hasToolCalls, fullText, completedToolParts, usageForResult);
    }

    private void persistPart(MessagePart part) {
        if (part == null || MessageService.INSTANCE == null) {
            return;
        }
        MessageService.INSTANCE.updatePart(part);
    }

}