package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import com.winning.ihs.agentrt.chat.input.CompactionTaskInput;
import com.winning.ihs.agentrt.chat.input.EnsureTitleInput;
import com.winning.ihs.agentrt.chat.input.RunMainTurnInput;
import com.winning.ihs.agentrt.chat.input.RunSubtaskInput;
import com.winning.ihs.agentrt.chat.compact.EntryPoint;
import com.winning.ihs.agentrt.chat.compact.PipelineResult;
import com.winning.ihs.agentrt.chat.dispatch.EnsureSessionTitle;
import com.winning.ihs.agentrt.sess.flow.SessionCompaction;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

/**
 * 主循环运行器 — 管理 PromptService 的主循环执行逻辑。
 *
 * 包含会话互斥锁、队列等待、中止控制、消息状态解析、分支执行等核心逻辑。
 * 与 TS MainLoopRunner 1:1 对齐。
 */
public class MainLoopRunner {
    private static final Logger log = LoggerFactory.getLogger(MainLoopRunner.class);
    private static final ConcurrentHashMap<String, AtomicBoolean> abortRequested = new ConcurrentHashMap<>();
    private final Map<String, PromptStateEntry> promptStates = new ConcurrentHashMap<>();

    // ─── 循环控制 ──────────────────────────────────────────────────────────────

    /** 循环控制信号 */
    private enum LoopSignal { CONTINUE, BREAK }

    /** 循环迭代状态 — 集中管理每轮迭代的可变数据 */
    private static class LoopState {
        final String sessionId;
        int step;
        List<ChatMessage> msgs;
        MessageInfo lastUser;
        MessageInfo lastAssistant;
        MessageInfo lastFinished;
        List<MessagePart> tasks = new ArrayList<>();
        String modelId;
        String providerId;

        LoopState(String sessionId) { this.sessionId = sessionId; }
    }

    // ─── 公共 API ──────────────────────────────────────────────────────────────

    /** 请求中止会话推理 — 设置中止标记并结束会话状态追踪 */
    public void requestAbort(String sessionId) {
        PromptStateEntry stateEntry = promptStates.get(sessionId);
        if (stateEntry != null && stateEntry.busy.get()) {
            abortRequested.computeIfAbsent(sessionId, k -> new AtomicBoolean()).set(true);
        } else {
            abortRequested.remove(sessionId);
            log.info("Abort requested for idle session {}, skip abort flag", sessionId);
        }
        SessionStateTracker.INSTANCE.finish(sessionId);
        log.info("Abort requested for session {}", sessionId);
    }

    /** 查询会话是否已请求中止 — 提供给流式处理与工具执行阶段快速感知中止状态 */
    public static boolean isAbortRequested(String sessionId) {
        AtomicBoolean flag = abortRequested.get(sessionId);
        return flag != null && flag.get();
    }

    /** ResumeWorker 重入入口 */
    public ChatMessage mainLoopPublic(String sessionId) {
        return mainLoop(sessionId, null, null);
    }

    public ChatMessage mainLoop(String sessionId, String extraSystemPrompt) {
        return mainLoop(sessionId, extraSystemPrompt, null);
    }

    public Map<String, PromptStateEntry> getPromptStates() { return promptStates; }

    // ─── 主循环入口 ────────────────────────────────────────────────────────────

    /**
     * 主循环核心方法 — 获取互斥锁后进入推理循环。
     *
     * pendingUserMsg: 在互斥锁获取后才加入消息存储的用户消息。
     * 用于 synthetic-user 场景，避免正在运行的主循环提前看到此消息。
     */
    public ChatMessage mainLoop(String sessionId, String extraSystemPrompt, ChatMessage pendingUserMsg) {
        PromptStateEntry stateEntry = acquireMutex(sessionId, pendingUserMsg);
        try {
            broadcastPendingMessage(sessionId, pendingUserMsg);

            LoopState state = new LoopState(sessionId);
            while (true) {
                if (isAbortRequested(sessionId)) {
                    log.info("MainLoop abort flag set, exiting for session {}", sessionId);
                    break;
                }
                SessionStateTracker.INSTANCE.start(sessionId);
                log.info("MainLoop step {} for session {}", state.step, sessionId);

                scanMessageState(state);
                if (state.lastUser == null) {
                    log.error("No user message found in session {}", sessionId);
                    break;
                }
                if (isReplyComplete(state)) {
                    log.info("Complete reply found, exiting MainLoop for session {}", sessionId);
                    break;
                }

                state.step++;
                if (state.step == 1) {
                    ensureTitle(state);
                }
                resolveModelAndProvider(state);

                MessagePart task = state.tasks.isEmpty() ? null
                        : state.tasks.remove(state.tasks.size() - 1);
                LoopSignal signal = routeBranch(state, task, extraSystemPrompt);
                if (signal == LoopSignal.BREAK) break;
            }
            return resolveFinalResult(sessionId);
        } finally {
            releaseMutex(sessionId, stateEntry);
        }
    }

    // ─── 互斥锁管理 ────────────────────────────────────────────────────────────

    /** 获取会话互斥锁 — 非空闲时排队等待，超时抛异常 */
    private PromptStateEntry acquireMutex(String sessionId, ChatMessage pendingUserMsg) {
        PromptStateEntry stateEntry = promptStates.computeIfAbsent(sessionId, k ->
                new PromptStateEntry(new AtomicBoolean(false)));
        if (!stateEntry.busy.compareAndSet(false, true)) {
            int queueTimeoutMs = AgentRTProp.INSTANCE.getStability().getQueueTimeout();
            log.info("Session {} is busy, queueing for {}ms{}", sessionId, queueTimeoutMs,
                    pendingUserMsg != null ? " (with pending synthetic user message)" : "");
            try {
                synchronized (stateEntry) { stateEntry.wait(queueTimeoutMs); }
                if (!stateEntry.busy.compareAndSet(false, true)) {
                    log.warn("Session {} still busy after queue timeout", sessionId);
                    throw new IllegalStateException("Session " + sessionId + " is busy (queue timeout)");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Session " + sessionId + " queue interrupted");
            }
        }
        return stateEntry;
    }

    /** 释放互斥锁 — 清除中止标记、释放锁、通知等待线程、广播完成事件 */
    private void releaseMutex(String sessionId, PromptStateEntry stateEntry) {
        abortRequested.remove(sessionId);
        stateEntry.busy.set(false);
        synchronized (stateEntry) { stateEntry.notifyAll(); }
        promptStates.remove(sessionId);
        SessionStateTracker.INSTANCE.finish(sessionId);
        GlobalBus.INSTANCE.broadcast("prompt.complete", Map.of("sessionID", sessionId));
    }

    // ─── Pending 消息广播 ──────────────────────────────────────────────────────

    /** 互斥锁获取后，将 pending 用户消息加入存储并广播 SSE 事件 */
    private void broadcastPendingMessage(String sessionId, ChatMessage pendingUserMsg) {
        if (pendingUserMsg == null) return;
        log.info("Adding pending synthetic user message for session {} after mutex acquisition", sessionId);
        MessageService.INSTANCE.getOrCreateSessionMessages(sessionId);
        MessageService.INSTANCE.addMessage(sessionId, pendingUserMsg);

        Map<String, Object> msgProps = new LinkedHashMap<>();
        msgProps.put("info", pendingUserMsg.getInfo());
        Map<String, Object> msgEvent = new LinkedHashMap<>();
        msgEvent.put("type", "message.updated");
        msgEvent.put("properties", msgProps);
        GlobalBus.INSTANCE.broadcast("message.updated", msgEvent);

        for (MessagePart part : pendingUserMsg.getParts()) {
            if (part != null) {
                Map<String, Object> partProps = new LinkedHashMap<>();
                partProps.put("part", part);
                Map<String, Object> partEvent = new LinkedHashMap<>();
                partEvent.put("type", "message.part.updated");
                partEvent.put("properties", partProps);
                GlobalBus.INSTANCE.broadcast("message.part.updated", partEvent);
            }
        }
    }

    // ─── 消息状态扫描 ──────────────────────────────────────────────────────────

    /** 反向遍历消息，解析 lastUser/lastAssistant/lastFinished 和待处理任务 */
    private void scanMessageState(LoopState state) {
        if (AgentRTProp.INSTANCE.getCompaction().isUsePipeline()) {
            state.msgs = CompactService.INSTANCE.getLLMMessages(state.sessionId);
        } else {
            state.msgs = new ArrayList<>(MessageService.INSTANCE.getMessages(state.sessionId));
        }
        state.lastUser = null;
        state.lastAssistant = null;
        state.lastFinished = null;
        state.tasks = new ArrayList<>();

        for (int i = state.msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = state.msgs.get(i);
            MessageInfo info = msg.getInfo();
            if (state.lastUser == null && info.getMessageType() == ChatMsgType.USER) {
                state.lastUser = info;
            }
            if (state.lastAssistant == null && info.getMessageType() == ChatMsgType.ASSISTANT) {
                state.lastAssistant = info;
            }
            if (state.lastFinished == null
                    && info.getMessageType() == ChatMsgType.ASSISTANT
                    && info.getFinish() != null) {
                state.lastFinished = info;
            }
            if (state.lastUser != null && state.lastFinished != null) break;
            for (MessagePart part : msg.getParts()) {
                if (part.getType() == MsgPartType.COMPACT
                        || part.getType() == MsgPartType.SUBTASK) {
                    state.tasks.add(part);
                }
            }
        }
    }

    // ─── 回复完整性检查 ────────────────────────────────────────────────────────

    /**
     * 检查最近的助手消息是否构成完整回复。
     * 与 MainLoop 不同：这里额外做 agent 匹配检查 — 不同 agent 的回复不视为完成。
     */
    private boolean isReplyComplete(LoopState state) {
        if (state.lastAssistant == null) return false;
        String finish = state.lastAssistant.getFinish();
        if (finish == null || finish.equals("tool-calls") || finish.equals("unknown")) {
            return false;
        }
        int lastUserIdx = -1, lastAssistantIdx = -1;
        for (int i = 0; i < state.msgs.size(); i++) {
            if (state.msgs.get(i).getInfo() == state.lastUser) lastUserIdx = i;
            if (state.msgs.get(i).getInfo() == state.lastAssistant) lastAssistantIdx = i;
        }
        if (lastAssistantIdx <= lastUserIdx) return false;

        // agent 匹配检查：不同 agent 的 assistant 消息不视为当前 user 消息的回复
        String userAgent = state.lastUser.getAgent();
        String assistantAgent = state.lastAssistant.getAgent();
        if (userAgent != null && assistantAgent != null && !userAgent.equals(assistantAgent)) {
            log.info("Assistant agent ({}) differs from user agent ({}) for session {}, not a complete reply",
                    assistantAgent, userAgent, state.sessionId);
            return false;
        }
        return true;
    }

    // ─── 模型/Provider 解析 ────────────────────────────────────────────────────

    /** 从 lastUser 解析当前轮次的 modelId 和 providerId */
    private void resolveModelAndProvider(LoopState state) {
        state.modelId = state.lastUser.getModel() != null
                ? state.lastUser.getModel()
                : ChatModelFactory.INSTANCE.getDefaultModelId();
        state.providerId = AgentResolver.resolveProviderId(state.modelId);
    }

    // ─── 分支路由 ──────────────────────────────────────────────────────────────

    /** 根据任务类型和溢出状态路由到对应分支 */
    private LoopSignal routeBranch(LoopState state, MessagePart task, String extraSystemPrompt) {
        // 分支 A：子任务
        if (task != null && task.getType() == MsgPartType.SUBTASK) {
            return runSubtaskBranch(state, task);
        }
        // 分支 B/C：压缩（显式任务 或 溢出检测）
        boolean hasCompactTask = task != null && task.getType() == MsgPartType.COMPACT;
        boolean overflowDetected = false;
        if (!hasCompactTask && task == null && state.lastFinished != null
                && !Boolean.TRUE.equals(state.lastFinished.getSummary())) {
            overflowDetected = CompactBridge.INSTANCE.isOverflow(
                    state.sessionId, state.msgs, state.modelId, state.lastFinished);
        }
        if (hasCompactTask || overflowDetected) {
            return runCompactionBranch(state, task, hasCompactTask, overflowDetected);
        }
        // 分支 D：正常轮次
        return runNormalTurnBranch(state, extraSystemPrompt);
    }

    /** 分支 A：执行子任务 */
    private LoopSignal runSubtaskBranch(LoopState state, MessagePart task) {
        log.info("Processing subtask for session {}", state.sessionId);
        RunSubtaskInput subtaskInput = new RunSubtaskInput(state.sessionId);
        subtaskInput.lastUser = state.lastUser;
        subtaskInput.task = task;
        subtaskInput.modelID = state.modelId;
        subtaskInput.providerID = state.providerId;
        subtaskInput.msgs = state.msgs;
        LoopSubtask.runSubtask(subtaskInput);
        return LoopSignal.CONTINUE;
    }

    /** 分支 B/C：执行压缩 — 新管道优先，旧系统降级 */
    private LoopSignal runCompactionBranch(LoopState state, MessagePart task,
                                            boolean hasCompactTask, boolean overflowDetected) {
        if (overflowDetected) {
            log.info("Overflow detected for session {}", state.sessionId);
        } else {
            log.info("Processing compaction task for session {}", state.sessionId);
        }
        // 新管道优先
        PipelineResult pr = CompactBridge.INSTANCE.runPipeline(state.sessionId,
                CompactService.INSTANCE.getLLMMessages(state.sessionId), state.modelId,
                EntryPoint.PRE_CHECK);
        if (pr != null) {
            if (pr.isFatal()) {
                log.info("[MainLoop] 管道标记 FATAL，退出循环: session={}", state.sessionId);
                return LoopSignal.BREAK;
            }
            if (pr.getLayerReached() >= 5) {
                // L5 穷尽所有压缩层，但压缩可能成功降 tokens 到阈值以下
                // 复检：压缩后的消息是否仍超限？
                boolean stillOverflows = CompactBridge.INSTANCE.isOverflow(
                        state.sessionId, pr.getResultMessages(), state.modelId, state.lastFinished);
                if (stillOverflows) {
                    log.info("[MainLoop] L5 压缩后仍超阈值，退出循环: session={}, layer={}",
                            state.sessionId, pr.getLayerReached());
                    return LoopSignal.BREAK;
                }
                log.info("[MainLoop] L5 压缩成功降至阈值以下，继续处理: session={}, layer={}",
                        state.sessionId, pr.getLayerReached());
            }
            return LoopSignal.CONTINUE;
        }
        // 旧系统降级
        if (overflowDetected) {
            SessionCompaction.INSTANCE.createCompactionTask(state.sessionId);
        } else {
            CompactionTaskInput compactionInput = new CompactionTaskInput(state.sessionId);
            compactionInput.lastUser = state.lastUser;
            compactionInput.msgs = state.msgs;
            compactionInput.task = task;
            CompactResult cr = LoopCompact.runCompactionTask(compactionInput);
            if (cr == CompactResult.STOP) return LoopSignal.BREAK;
        }
        return LoopSignal.CONTINUE;
    }

    /** 分支 D：执行正常轮次 */
    private LoopSignal runNormalTurnBranch(LoopState state, String extraSystemPrompt) {
        log.info("Running normal turn (step {}) for session {}", state.step, state.sessionId);
        GlobalBus.INSTANCE.broadcast("prompt.turn",
                Map.of("sessionID", state.sessionId, "step", state.step));

        RunMainTurnInput turnInput = new RunMainTurnInput(state.sessionId);
        turnInput.step = state.step;
        turnInput.lastUser = state.lastUser;
        turnInput.lastFinished = state.lastFinished;
        turnInput.msgs = state.msgs;
        turnInput.modelID = state.modelId;
        turnInput.providerID = state.providerId;
        turnInput.agentName = resolveAgentName(state);
        turnInput.extraSystemPrompt = extraSystemPrompt;
        turnInput.replacer = null;

        TurnResult turnResult = LLMLoopTurn.runMainTurn(turnInput);
        if (turnResult == TurnResult.STOP) return LoopSignal.BREAK;
        if (turnResult == TurnResult.SUSPEND) return LoopSignal.BREAK;
        if (turnResult == TurnResult.COMPACT) {
            PipelineResult pr = CompactBridge.INSTANCE.runPipeline(state.sessionId,
                    CompactService.INSTANCE.getLLMMessages(state.sessionId), state.modelId,
                    EntryPoint.POST_CHECK);
            if (pr != null) {
                if (pr.isFatal()) {
                    log.info("[MainLoop] POST_CHECK 管道标记 FATAL，退出循环: session={}", state.sessionId);
                    return LoopSignal.BREAK;
                }
                if (pr.getLayerReached() >= 5) {
                    boolean stillOverflows = CompactBridge.INSTANCE.isOverflow(
                            state.sessionId, pr.getResultMessages(), state.modelId, state.lastFinished);
                    if (stillOverflows) {
                        log.info("[MainLoop] POST_CHECK L5 压缩后仍超阈值，退出循环: session={}", state.sessionId);
                        return LoopSignal.BREAK;
                    }
                    log.info("[MainLoop] POST_CHECK L5 压缩成功降至阈值以下，继续处理: session={}", state.sessionId);
                }
                return LoopSignal.CONTINUE;
            }
            SessionCompaction.INSTANCE.createCompactionTask(state.sessionId);
        }
        return LoopSignal.CONTINUE;
    }

    // ─── 工具方法 ──────────────────────────────────────────────────────────────

    /** 第一轮时生成会话标题 — 从 MainLoop.ensureTitle() 迁移 */
    private void ensureTitle(LoopState state) {
        String titleModelId = state.lastUser.getModel() != null
                ? state.lastUser.getModel()
                : ChatModelFactory.INSTANCE.getDefaultModelId();
        String titleProviderId = AgentResolver.resolveProviderId(titleModelId);

        EnsureTitleInput titleInput = new EnsureTitleInput(state.sessionId);
        titleInput.history = state.msgs;
        titleInput.modelID = titleModelId;
        titleInput.providerID = titleProviderId;
        EnsureSessionTitle.ensureTitle(titleInput);
    }

    /** 解析 agent 名称 — 优先用 lastUser 的 agent，否则用 AgentResolver */
    private String resolveAgentName(LoopState state) {
        if (state.lastUser != null && state.lastUser.getAgent() != null
                && !state.lastUser.getAgent().isBlank()) {
            return state.lastUser.getAgent();
        }
        return AgentResolver.effectiveAgent(state.sessionId);
    }

    /** 后循环修剪 + 查找最终的非用户消息作为返回结果 */
    private ChatMessage resolveFinalResult(String sessionId) {
        List<ChatMessage> pruneMsgs = AgentRTProp.INSTANCE.getCompaction().isUsePipeline()
                ? CompactService.INSTANCE.getLLMMessages(sessionId)
                : new ArrayList<>(MessageService.INSTANCE.getMessages(sessionId));
        CompactBridge.INSTANCE.postLoopPrune(sessionId, pruneMsgs);

        List<ChatMessage> finalMsgs = MessageService.INSTANCE.getMessages(sessionId);
        for (int i = finalMsgs.size() - 1; i >= 0; i--) {
            if (finalMsgs.get(i).getInfo().getMessageType() != ChatMsgType.USER) {
                return finalMsgs.get(i);
            }
        }
        return null;
    }
}
