package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.chat.compact.*;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 压缩桥接层 — 连接引擎主循环与 CompactionPipeline 的中间层。
 * <p>
 * 提供三个核心方法：
 * - isOverflow(): 溢出检测（替代 SessionCompaction.isOverflow）
 * - runPipeline(): 执行五层压缩管道并替换消息列表
 * - postLoopPrune(): 后循环修剪
 * <p>
 * 所有压缩均写入 CompactService，原始消息不可变。
 */
@Component
public class CompactBridge {

    public CompactBridge() { INSTANCE = this; }
    public static volatile CompactBridge INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(CompactBridge.class);

    private final CompactPipelineFactory pipelineFactory = new CompactPipelineFactory();

    // ===== 核心方法 =====

    /**
     * 检测会话消息是否溢出（超限）。
     * <p>
     * 使用 OverflowDetector（可配置阈值）判定是否超限。
     *
     * @param sessionId    会话 ID
     * @param msgs         消息列表
     * @param modelId      模型 ID
     * @param lastFinished 上一条已完成的助手消息（旧系统需要）
     * @return true=超限
     */
    public boolean isOverflow(String sessionId, List<ChatMessage> msgs,
                               String modelId, MessageInfo lastFinished) {
        return isOverflow(sessionId, msgs, modelId, lastFinished, EntryPoint.PRE_CHECK);
    }

    /**
     * 检测会话消息是否溢出（超限），按入口类型使用对应阈值。
     *
     * @param entryPoint PRE_CHECK / POST_CHECK（PTL_ERROR 不用于溢出预检）
     */
    public boolean isOverflow(String sessionId, List<ChatMessage> msgs,
                               String modelId, MessageInfo lastFinished,
                               EntryPoint entryPoint) {
        CompactionConfig config = AgentRTProp.INSTANCE.getCompaction();
        OverflowDetector detector = new OverflowDetector();
        int modelTokenLimit = L0TokenEstimatorV2.getModelTokenLimit(modelId);
        EntryPoint effectiveEntry = entryPoint != null ? entryPoint : EntryPoint.PRE_CHECK;
        int threshold = detector.calculateThreshold(modelTokenLimit, effectiveEntry, config);
        int estimated = L0TokenEstimatorV2.estimateTokens(msgs);
        boolean overflow = detector.isOverflow(msgs, threshold);
        log.info("[Bridge] 溢出检测: session={}, entryPoint={}, tokens={}, threshold={}, overflow={}, model={}, msgsCount={}",
                sessionId, effectiveEntry, estimated, threshold, overflow, modelId, msgs.size());
        return overflow;
    }

    /**
     * Turn 开始前 PRE_CHECK：若 LLM 可见消息已溢出则执行压缩管道。
     *
     * @return PipelineResult（已压缩），或 null（未开启管道 / 未溢出）
     */
    public PipelineResult runPreCheckIfNeeded(String sessionId, String modelId) {
        List<ChatMessage> msgs = CompactService.INSTANCE.getLLMMessages(sessionId);
        if (!isOverflow(sessionId, msgs, modelId, null, EntryPoint.PRE_CHECK)) {
            return null;
        }

        log.warn("[PRE_CHECK] Overflow detected before turn, session={}, running compaction pipeline", sessionId);
        return runPipeline(sessionId, msgs, modelId, EntryPoint.PRE_CHECK);
    }

    /**
     * StepFinish / POST_CHECK 入口：Turn 完成后执行压缩管道。
     * <p>
     * 调用方（如 AfterLoopHandler → MainLoopRunner COMPACT 分支）已确认需要压缩时直接调用，
     * 不再重复溢出检测（StepFinish 基于实际 token usage 判定）。
     *
     * @return PipelineResult（已压缩），或 null（未开启管道）
     */
    public PipelineResult runPostCheckCompaction(String sessionId, String modelId) {
        List<ChatMessage> msgs = CompactService.INSTANCE.getLLMMessages(sessionId);
        log.warn("[POST_CHECK] StepFinish compaction triggered, session={}, running compaction pipeline", sessionId);
        return runPipeline(sessionId, msgs, modelId, EntryPoint.POST_CHECK);
    }

    /**
     * POST_CHECK 条件触发：工具执行后检测溢出再压缩（与 SessionProcessor 一致）。
     *
     * @return PipelineResult（已压缩），或 null（未开启管道 / 未溢出）
     */
    public PipelineResult runPostCheckIfNeeded(String sessionId, String modelId) {
        List<ChatMessage> msgs = CompactService.INSTANCE.getLLMMessages(sessionId);
        if (!isOverflow(sessionId, msgs, modelId, null, EntryPoint.POST_CHECK)) {
            return null;
        }

        log.warn("[POST_CHECK] Overflow detected after turn, session={}, running compaction pipeline", sessionId);
        return runPipeline(sessionId, msgs, modelId, EntryPoint.POST_CHECK);
    }

    /**
     * 执行五层压缩管道，保存压缩上下文，广播 SSE 事件。
     * <p>
     * 原始消息不被替换，压缩结果保存到 CompactService 供 getLLMMessages 拼接。
     *
     * @param sessionId  会话 ID
     * @param msgs       LLM 可见消息列表
     * @param modelId    模型 ID
     * @param entryPoint 入口类型（PRE_CHECK / POST_CHECK / PTL_ERROR）
     * @return PipelineResult，异常时可能为 null
     */
    public PipelineResult runPipeline(String sessionId, List<ChatMessage> msgs,
                                       String modelId, EntryPoint entryPoint) {
        CompactionConfig config = AgentRTProp.INSTANCE.getCompaction();
        EntryPoint effectiveEntry = entryPoint != null ? entryPoint : EntryPoint.PRE_CHECK;
        long startedAt = System.currentTimeMillis();

        log.info("[Bridge] 开始执行压缩管道: session={}, entryPoint={}, msgs={}, model={}",
                sessionId, effectiveEntry, msgs.size(), modelId);

        broadcastCompactStartedEvent(sessionId, effectiveEntry, startedAt);

        try {
            // 创建管道实例（每个 session 独立熔断器）
            CompactPipeline pipeline = pipelineFactory.create(sessionId);

            // 构造 RecoveryContext — 从消息列表提取恢复上下文（userQuery/currentPlan）
            RecoveryContext recoveryCtx = buildRecoveryContext(sessionId, msgs);

            // 执行管道（带 RecoveryContext，恢复管线注入文件/Skill/Plan 片段）
            PipelineResult result = pipeline.execute(msgs, config, effectiveEntry, modelId, sessionId, recoveryCtx);
            long durationMs = System.currentTimeMillis() - startedAt;

            if (result == null || result.getResultMessages() == null) {
                log.warn("[Bridge] 管道返回空结果: session={}", sessionId);
                broadcastCompactFinishedEvent(sessionId, effectiveEntry, durationMs, null, false);
                return result;
            }

            // FATAL 不落库：保留上一次有效 compact 快照，避免会话软死锁（管道优化 §9.2 R1）
            if (result.isFatal()) {
                log.warn("[Bridge] 压缩管道 FATAL，跳过落库保留上次快照: session={}, layer={}, entry={}",
                        sessionId, result.getLayerReached(), effectiveEntry);
                broadcastCompactFatalEvent(sessionId, result, effectiveEntry, msgs, durationMs);
                broadcastCompactFinishedEvent(sessionId, effectiveEntry, durationMs, result.getLayerReached(), false);
                return result;
            }

            // USER 消息保底已下沉至 CompactPipeline，此处直接使用管道输出
            List<ChatMessage> newMessages = result.getResultMessages();

            // 保存压缩上下文到 CompactService（内存立即 + DB 异步）
            CompactContext ctx = CompactContext.fromPipelineResult(result, newMessages);
            CompactService.INSTANCE.save(sessionId, ctx);

            // 广播 SSE 事件通知前端
            broadcastCompactCreatedEvent(sessionId, ctx, effectiveEntry, durationMs, result.getTotalTokensSaved());

            log.info("[Bridge] 压缩管道完成: session={}, layer={}, durationMs={}, saved={} tokens, {}→{} msgs",
                    sessionId, result.getLayerReached(), durationMs, result.getTotalTokensSaved(),
                    msgs.size(), newMessages.size());

            return result;

        } catch (Exception e) {
            long durationMs = System.currentTimeMillis() - startedAt;
            broadcastCompactFinishedEvent(sessionId, effectiveEntry, durationMs, null, false);
            log.error("[Bridge] 压缩管道异常: session={}, error={}", sessionId, e.getMessage(), e);
            return null;
        }
    }

    /**
     * 后循环预防性修剪 — 在 LLM 可见路径上折叠旧工具输出，写入 CompactService，不改原始消息。
     * <p>
     * 语义对齐旧 prune：保留最近 10 条消息，更早的已完成工具结果替换为占位文本。
     *
     * @param sessionId 会话 ID
     * @param msgs      原始消息列表（仅用于日志，实际处理 getLLMMessages 结果）
     */
    public void postLoopPrune(String sessionId, List<ChatMessage> msgs) {
        CompactionConfig config = AgentRTProp.INSTANCE.getCompaction();
        if (!config.isPrune()) {
            return;
        }

        List<ChatMessage> llmMsgs = new ArrayList<>(CompactService.INSTANCE.getLLMMessages(sessionId));
        if (llmMsgs.size() <= 10) {
            return;
        }

        Set<String> protectedTools = config.getToolBudget().getProtectedTools();
        int keepThreshold = llmMsgs.size() - 10;
        List<ChatMessage> pruned = new ArrayList<>(llmMsgs.size());
        boolean changed = false;

        for (int i = 0; i < llmMsgs.size(); i++) {
            ChatMessage msg = llmMsgs.get(i);
            if (i >= keepThreshold) {
                pruned.add(msg);
                continue;
            }
            ChatMessage trimmed = pruneOldToolParts(msg, protectedTools);
            if (trimmed != msg) {
                changed = true;
            }
            pruned.add(trimmed);
        }

        if (!changed) {
            return;
        }

        int before = L0TokenEstimatorV2.estimateTokens(llmMsgs);
        int after = L0TokenEstimatorV2.estimateTokens(pruned);
        if (after >= before) {
            return;
        }

        PipelineResult result = new PipelineResult(pruned, 3, EntryPoint.POST_CHECK,
                before - after, false, null, null, false);
        CompactContext ctx = CompactContext.fromPipelineResult(result, pruned);
        CompactService.INSTANCE.save(sessionId, ctx);
        log.info("[Bridge] 预防性修剪完成: session={}, saved={} tokens, {}→{} msgs",
                sessionId, before - after, llmMsgs.size(), pruned.size());
    }

    private ChatMessage pruneOldToolParts(ChatMessage msg, Set<String> protectedTools) {
        if (msg.getParts() == null || msg.getParts().isEmpty()) {
            return msg;
        }

        List<MessagePart> newParts = new ArrayList<>(msg.getParts().size());
        boolean modified = false;

        for (MessagePart part : msg.getParts()) {
            if (part.getType() == MsgPartType.TOOL && part.getState() != null
                    && part.getState().getStatus() == ToolState.ToolStatus.COMPLETED) {
                String toolName = part.getTool();
                if (toolName != null && protectedTools.contains(toolName)) {
                    newParts.add(part);
                    continue;
                }
                String placeholder = "[tool result pruned - " + (toolName != null ? toolName : "tool") + "]";
                newParts.add(MessagePart.builder()
                        .type(MsgPartType.TEXT)
                        .id(part.getId())
                        .text(placeholder)
                        .synthetic(true)
                        .build());
                modified = true;
            } else {
                newParts.add(part);
            }
        }

        return modified ? new ChatMessage(msg.getInfo(), newParts) : msg;
    }

    /**
     * 清理 session 的熔断器资源。
     * 在 session 结束时调用。
     */
    public void removeSession(String sessionId) {
        pipelineFactory.removeSession(sessionId);
    }

    // ===== SSE 广播 =====

    private void broadcastCompactStartedEvent(String sessionId, EntryPoint entryPoint, long startedAt) {
        try {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", "session.compact.started");
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("sessionID", sessionId);
            props.put("entryPoint", entryPoint != null ? entryPoint.name() : EntryPoint.PRE_CHECK.name());
            props.put("startedAt", startedAt);
            event.put("properties", props);
            GlobalBus.INSTANCE.broadcast("session.compact.started", event);
        } catch (Exception e) {
            log.warn("[Bridge] compact.started SSE 广播失败: session={}, error={}", sessionId, e.getMessage());
        }
    }

    private void broadcastCompactFinishedEvent(String sessionId, EntryPoint entryPoint,
                                               long durationMs, Integer layer, boolean success) {
        try {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", "session.compact.finished");
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("sessionID", sessionId);
            props.put("entryPoint", entryPoint != null ? entryPoint.name() : EntryPoint.PRE_CHECK.name());
            props.put("durationMs", durationMs);
            if (layer != null) {
                props.put("layer", layer);
            }
            props.put("success", success);
            event.put("properties", props);
            GlobalBus.INSTANCE.broadcast("session.compact.finished", event);
        } catch (Exception e) {
            log.warn("[Bridge] compact.finished SSE 广播失败: session={}, error={}", sessionId, e.getMessage());
        }
    }

    /**
     * 广播压缩上下文创建事件 — 通知前端压缩已完成。
     * <p>
     * 原始消息不再被替换，前端通过 session.compact.created 事件
     * 得知压缩已完成，可选择性刷新消息列表或显示压缩摘要。
     */
    private void broadcastCompactCreatedEvent(String sessionId, CompactContext ctx,
                                              EntryPoint entryPoint, long durationMs, int tokensSaved) {
        try {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", "session.compact.created");
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("sessionID", sessionId);
            props.put("layer", ctx.getLayer());
            props.put("compactMsgCount", ctx.getCompactMessages().size());
            props.put("tokenCount", ctx.getTokenCount());
            props.put("lastOriginalMsgId", ctx.getLastOriginalMsgId());
            props.put("generation", ctx.getGeneration());
            props.put("entryPoint", entryPoint != null ? entryPoint.name() : EntryPoint.PRE_CHECK.name());
            props.put("durationMs", durationMs);
            props.put("tokensSaved", tokensSaved);
            event.put("properties", props);
            GlobalBus.INSTANCE.broadcast("session.compact.created", event);
            broadcastCompactFinishedEvent(sessionId, entryPoint, durationMs, ctx.getLayer(), true);

        } catch (Exception e) {
            log.warn("[Bridge] SSE 广播失败: session={}, error={}", sessionId, e.getMessage());
        }
    }

    /**
     * 广播 FATAL 事件 — 前端展示可操作提示（新开会话 / 清除压缩上下文）。
     */
    private void broadcastCompactFatalEvent(String sessionId, PipelineResult result,
                                            EntryPoint entryPoint, List<ChatMessage> inputMsgs,
                                            long durationMs) {
        try {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", "session.compact.fatal");
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("sessionID", sessionId);
            props.put("layer", result.getLayerReached());
            props.put("entryPoint", entryPoint != null ? entryPoint.name() : EntryPoint.PRE_CHECK.name());
            props.put("inputMsgCount", inputMsgs != null ? inputMsgs.size() : 0);
            props.put("durationMs", durationMs);
            props.put("hint", "上下文无法压缩至安全水位，请新开会话或清除压缩上下文后继续");
            event.put("properties", props);
            GlobalBus.INSTANCE.broadcast("session.compact.fatal", event);
        } catch (Exception e) {
            log.warn("[Bridge] FATAL SSE 广播失败: session={}, error={}", sessionId, e.getMessage());
        }
    }

    // ===== RecoveryContext 填充（步骤 5.1） =====

    /**
     * 构造 RecoveryContext — 从消息列表和其他数据源提取恢复上下文。
     * <p>
     * 当前实现：sessionId + userQuery 从消息列表提取，currentPlan 从 SessionTodo 获取，
     * recentFiles / activeSkillNames / predefinedMemories 暂时为 null（后续迭代接入）。
     */
    public RecoveryContext buildRecoveryContext(String sessionId, List<ChatMessage> msgs) {
        return RecoveryContext.builder()
                .sessionId(sessionId)
                .userQuery(findLastUserQuery(msgs))
                .currentPlan(findCurrentPlan(sessionId))
                // 以下数据源暂未接入，设为 null
                .recentFiles(null)
                .activeSkillNames(null)
                .predefinedMemories(null)
                .build();
    }

    /**
     * 从消息列表反向查找最后一条 USER 消息的文本。
     */
    private String findLastUserQuery(List<ChatMessage> msgs) {
        if (msgs == null || msgs.isEmpty()) return null;
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg.getInfo() != null && msg.getInfo().getMessageType() == ChatMsgType.USER) {
                StringBuilder sb = new StringBuilder();
                if (msg.getParts() != null) {
                    for (var part : msg.getParts()) {
                        if (part.getText() != null && !part.getText().isEmpty()) {
                            sb.append(part.getText());
                        }
                    }
                }
                String text = sb.toString().trim();
                return text.isEmpty() ? null : text;
            }
        }
        return null;
    }

    /**
     * 从 SessionTodo 获取当前计划文本。
     */
    private String findCurrentPlan(String sessionId) {
        try {
            List<SessionTodo.Info> todos = SessionTodo.currentTodos(sessionId);
            if (todos == null || todos.isEmpty()) return null;
            StringBuilder sb = new StringBuilder();
            for (SessionTodo.Info todo : todos) {
                sb.append("- [").append(todo.getStatus() != null ? todo.getStatus() : "?").append("] ");
                sb.append(todo.getContent() != null ? todo.getContent() : "");
                sb.append("\n");
            }
            String text = sb.toString().trim();
            return text.isEmpty() ? null : text;
        } catch (Exception e) {
            log.debug("[Bridge] 获取 SessionTodo 失败: {}", e.getMessage());
            return null;
        }
    }
}
