package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentRegistry;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import com.winning.ihs.agentrt.chat.input.CompactionTaskInput;
import com.winning.ihs.agentrt.chat.input.RunMainTurnInput;
import com.winning.ihs.agentrt.chat.input.OverflowCreateInput;
import com.winning.ihs.agentrt.chat.input.RunSubtaskInput;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeBinder;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.compact.EntryPoint;
import com.winning.ihs.agentrt.chat.compact.PipelineResult;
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
    private static final Logger log = LoggerFactory.getLogger(MainLoopRunner.class); // 日志器
    private static final ConcurrentHashMap<String, AtomicBoolean> abortRequested = new ConcurrentHashMap<>(); // 中止请求标记
    private final Map<String, PromptStateEntry> promptStates = new ConcurrentHashMap<>(); // 会话状态注册表
    private final Set<String> memoryFlushedSessions = ConcurrentHashMap.newKeySet(); // 已执行内存刷写的会话集合
    /** 请求中止会话推理 — 幂等设置中止标记、唤醒排队线程，并级联中止所有子会话 */
    public void requestAbort(String sessionId) {
        abortRequested.computeIfAbsent(sessionId, k -> new AtomicBoolean()).set(true);
        PromptStateEntry stateEntry = promptStates.get(sessionId);
        boolean loopBusy = stateEntry != null && stateEntry.busy.get();
        if (stateEntry != null) {
            synchronized (stateEntry) { stateEntry.notifyAll(); }
        }
        if (!loopBusy) {
            log.info("Abort requested for session {} (no active mainLoop mutex holder)", sessionId);
        } else {
            log.info("Abort requested for session {} while mainLoop is active; "
                    + "will take effect after current step/tool returns (HTTP tools honor read timeout)",
                    sessionId);
        }
        // P0-3: 级联中止所有后代会话
        Set<String> descendants = SessionHierarchy.INSTANCE.getAllDescendants(sessionId);
        if (!descendants.isEmpty()) {
            log.info("Cascade abort to {} descendant sessions of {}", descendants.size(), sessionId);
            for (String childId : descendants) {
                abortRequested.computeIfAbsent(childId, k -> new AtomicBoolean()).set(true);
                PromptStateEntry childState = promptStates.get(childId);
                if (childState != null) {
                    synchronized (childState) { childState.notifyAll(); }
                }
            }
        }
        // 主循环未持锁但 tracker 仍 busy（例如 SSE 丢失后的僵死态）时补发 idle
        if (!loopBusy
                && SessionStateTracker.INSTANCE != null
                && SessionStateTracker.INSTANCE.isBusy(sessionId)) {
            SessionStateTracker.INSTANCE.finish(sessionId);
        }
        log.info("Abort requested for session {}", sessionId);
    }

    /** 新一轮 prompt 开始前清除中止标记，避免影响后续正常推理 */
    public static void clearAbortRequest(String sessionId) {
        abortRequested.remove(sessionId);
    }

    /**
     * 查询会话是否已请求中止。
     * 提供给流式处理与工具执行阶段快速感知中止状态。
     */
    public static boolean isAbortRequested(String sessionId) {
        AtomicBoolean flag = abortRequested.get(sessionId);
        return flag != null && flag.get();
    }
    /** ResumeWorker 重入入口 */
    public ChatMessage mainLoopPublic(String sessionId) {
        return mainLoop(sessionId, null, null);
    }
    /**
     * 主循环核心方法 — 获取互斥锁后进入推理循环。
     *
     * 每轮解析消息状态，根据分支类型执行不同路径，
     * 直到获得完整回复或遇到中止/错误时退出。
     *
     * pendingUserMsg: 在互斥锁获取后才加入消息存储的用户消息。
     * 用于 synthetic-user 场景（全部执行等），避免正在运行的
     * 主循环在下一轮迭代中提前看到此消息并为其创建 assistant 消息。
     */
    public ChatMessage mainLoop(String sessionId, String extraSystemPrompt) {
        return mainLoop(sessionId, extraSystemPrompt, null);
    }

    public ChatMessage mainLoop(String sessionId, String extraSystemPrompt, ChatMessage pendingUserMsg) {
        // 获取或创建会话状态条目
        PromptStateEntry stateEntry = promptStates.computeIfAbsent(sessionId, k ->
                new PromptStateEntry(new AtomicBoolean(false)));
        // P0-1: 从会话层级计算并设置嵌套深度（顶层=0）
        stateEntry.depth = SessionHierarchy.INSTANCE.getDepth(sessionId);
        // 互斥锁竞争 — 非空闲则排队等待
        if (!stateEntry.busy.compareAndSet(false, true)) {
            int queueTimeoutMs = AgentRTProp.INSTANCE.getStability().getQueueTimeout();
            log.info("Session {} is busy, queueing for {}ms{}", sessionId, queueTimeoutMs,
                    pendingUserMsg != null ? " (with pending synthetic user message)" : "");
            try {
                synchronized (stateEntry) {
                    stateEntry.wait(queueTimeoutMs);
                }
                if (!stateEntry.busy.compareAndSet(false, true)) {
                    log.warn("Session {} still busy after queue timeout", sessionId);
                    throw new IllegalStateException("Session " + sessionId + " is busy (queue timeout)");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Session " + sessionId + " queue interrupted");
            }
        }
        boolean errored = false;
        try {
            if (isAbortRequested(sessionId)) {
                log.info("MainLoop abort already requested before work, exiting for session {}", sessionId);
                return null;
            }
            // 互斥锁获取后，将 pending 用户消息加入消息存储
            if (pendingUserMsg != null) {
                log.info("Adding pending synthetic user message for session {} after mutex acquisition", sessionId);
                MessageService.INSTANCE.getOrCreateSessionMessages(sessionId);
                MessageService.INSTANCE.addMessage(sessionId, pendingUserMsg);
                // 广播 SSE 事件，让前端看到用户消息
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
            int step = 0; // 轮次计数
            while (true) {
                // 检查中止标记
                AtomicBoolean ar = abortRequested.get(sessionId);
                if (ar != null && ar.get()) {
                    log.info("MainLoop abort flag set, exiting for session {}", sessionId);
                    break;
                }
                SessionStateTracker.INSTANCE.start(sessionId);
                log.info("MainLoop step {} for session {}", step, sessionId);
                try {
                    // 反向遍历查找最近的关键消息
                    List<ChatMessage> msgs = new ArrayList<>(MessageService.INSTANCE.getMessages(sessionId));
                    if (shouldRepairDanglingAssistant(msgs)) {
                        repairDanglingAssistant(msgs, sessionId);
                        break;
                    }
                    if (shouldStopForTerminalAssistant(msgs)) {
                        log.info("Terminal assistant already completed for session {}, stop main loop", sessionId);
                        break;
                    }
                    MessageInfo lastUser = null; // 最近的用户消息
                    MessageInfo lastAssistant = null; // 最近的助手消息
                    MessageInfo lastFinished = null; // 最近已完成的助手消息
                    List<MessagePart> tasks = new ArrayList<>(); // 待处理的任务列表
                    for (int i = msgs.size() - 1; i >= 0; i--) {
                        ChatMessage msg = msgs.get(i);
                        MessageInfo info = msg.getInfo();
                        if (lastUser == null && info.getMessageType() == ChatMsgType.USER) lastUser = info;
                        if (lastAssistant == null && info.getMessageType() == ChatMsgType.ASSISTANT)
                            lastAssistant = info;
                        if (lastFinished == null && info.getMessageType() == ChatMsgType.ASSISTANT && info.getFinish() != null)
                            lastFinished = info;
                        if (lastUser != null && lastFinished != null) break;
                        for (MessagePart part : msg.getParts()) {
                            if (part.getType() == MsgPartType.COMPACT ||
                                    part.getType() == MsgPartType.SUBTASK) {
                                tasks.add(part);
                            }
                        }
                    }
                    if (lastUser == null) {
                        log.error("No user message found in session {}", sessionId);
                        break;
                    }
                    // 检查是否有完整助手回复
                    if (lastAssistant != null) {
                        String finish = lastAssistant.getFinish();
                        if (isTerminalAssistantFinish(finish)) {
                            int lastUserIdx = -1, lastAssistantIdx = -1;
                            for (int i = 0; i < msgs.size(); i++) {
                                if (msgs.get(i).getInfo() == lastUser) lastUserIdx = i;
                                if (msgs.get(i).getInfo() == lastAssistant) lastAssistantIdx = i;
                            }
                            if (lastAssistantIdx > lastUserIdx) {
                                // agent 匹配检查：不同 agent 的 assistant 消息不视为当前 user 消息的回复
                                String userAgent = lastUser.getAgent();
                                String assistantAgent = lastAssistant.getAgent();
                                if (userAgent != null && assistantAgent != null && !userAgent.equals(assistantAgent)) {
                                    log.info("Assistant agent ({}) differs from user agent ({}) for session {}, not a complete reply",
                                            assistantAgent, userAgent, sessionId);
                                    // agent 不匹配 → 不是完整回复，继续执行 turn
                                } else if (userAgent == null || assistantAgent == null) {
                                    // agent 信息缺失时无法确认是否匹配，也视为不完整回复，继续执行 turn
                                    log.info("Agent info missing (user={}, assistant={}) for session {}, not a complete reply",
                                            userAgent, assistantAgent, sessionId);
                                } else {
                                    log.info("Complete reply found, exiting MainLoop for session {}", sessionId);
                                    break;
                                }
                            }
                        }
                    }
                    step++; // 递增轮次
                    // P0-2: 步数限制检查 — 超过 agent 配置的最大步数时中止循环
                    String currentAgentName = lastUser.getAgent() != null && !lastUser.getAgent().isBlank()
                            ? lastUser.getAgent() : AgentResolver.effectiveAgent(sessionId);
                    AgentInfo currentAgentInfo = AgentRegistry.get(currentAgentName);
                    if (currentAgentInfo != null && currentAgentInfo.getSteps() != null) {
                        int maxTurns = currentAgentInfo.getSteps();
                        if (step > maxTurns) {
                            log.warn("Session {} exceeded max turns {} for agent '{}', stopping loop",
                                    sessionId, maxTurns, currentAgentName);
                            break;
                        }
                    }
                    String modelId = lastUser.getModel() != null ? lastUser.getModel() : ChatModelFactory.INSTANCE.getDefaultModelId(); // 解析模型 ID
                    String providerId = AgentResolver.resolveProviderId(modelId); // 解析 Provider ID
                    MessagePart task = tasks.isEmpty() ? null : tasks.remove(tasks.size() - 1); // 取最近的任务
                    // 分支 A：子任务处理
                    if (task != null && task.getType() == MsgPartType.SUBTASK) {
                        log.info("Processing subtask for session {}", sessionId);
                        RunSubtaskInput subtaskInput = new RunSubtaskInput(sessionId);
                        subtaskInput.lastUser = lastUser;
                        subtaskInput.task = task;
                        subtaskInput.modelID = modelId;
                        subtaskInput.providerID = providerId;
                        subtaskInput.msgs = msgs;
                        subtaskInput.depth = stateEntry.depth + 1; // P0-1: 子任务深度+1
                        LoopSubtask.runSubtask(subtaskInput);
                        continue;
                    }
                    // 分支 B：上下文压缩
                    if (task != null && task.getType() == MsgPartType.COMPACT) {
                        if (AgentRTProp.INSTANCE.getCompaction().isUsePipeline()) {
                            log.info("Processing compaction via pipeline for session {}", sessionId);
                            List<ChatMessage> llmMsgs = CompactService.INSTANCE.getLLMMessages(sessionId);
                            PipelineResult pr = CompactBridge.INSTANCE.runPipeline(
                                    sessionId, llmMsgs, modelId, EntryPoint.POST_CHECK);
                            if (pr != null && pr.isFatal()) break;
                            continue;
                        }
                        log.info("Processing compaction for session {}", sessionId);
                        CompactionTaskInput compactionInput = new CompactionTaskInput(sessionId);
                        compactionInput.lastUser = lastUser;
                        compactionInput.msgs = msgs;
                        compactionInput.task = task;
                        CompactResult cr = LoopCompact.runCompactionTask(compactionInput);
                        if (cr == CompactResult.STOP) break;
                        continue;
                    }
                    // 分支 C：溢出处理
                    if (task == null && lastFinished != null && !Boolean.TRUE.equals(lastFinished.getSummary())) {
                        if (SessionCompaction.INSTANCE.isOverflow(sessionId, lastFinished, modelId)) {
                            log.info("Overflow detected for session {}", sessionId);
                            OverflowCreateInput overflowInput =
                                    new OverflowCreateInput(sessionId);
                            overflowInput.lastUser = lastUser;
                            overflowInput.lastFinished = lastFinished;
                            overflowInput.modelID = modelId;
                            overflowInput.providerID = providerId;
                            overflowInput.msgs = msgs;
                            LoopCompact.runOverflowFlushAndCreate(overflowInput, memoryFlushedSessions);
                            continue;
                        }
                    }
                    // 分支 D：正常轮次执行
                    log.info("Running normal turn (step {}) for session {}", step, sessionId);
                    GlobalBus.INSTANCE.broadcast("prompt.turn", Map.of(
                            "type", "prompt.turn", "properties", Map.of("sessionID", sessionId, "step", step))); // 广播轮次事件
                    RunMainTurnInput turnInput = new RunMainTurnInput(sessionId);
                    turnInput.step = step;
                    turnInput.lastUser = lastUser;
                    turnInput.lastFinished = lastFinished;
                    turnInput.msgs = msgs;
                    turnInput.modelID = modelId;
                    turnInput.providerID = providerId;
                    turnInput.agentName = lastUser != null && lastUser.getAgent() != null && !lastUser.getAgent().isBlank()
                            ? lastUser.getAgent()
                            : AgentResolver.effectiveAgent(sessionId);
                    DgSpaceRuntimeBinder.bindForAgentName(turnInput.agentName);
                    turnInput.extraSystemPrompt = extraSystemPrompt;
                    TurnResult turnResult = LLMLoopTurn.runMainTurn(turnInput);
                    log.info("Turn result for session {}: {}", sessionId, turnResult);
                    if (turnResult == TurnResult.STOP) break;
                    if (turnResult == TurnResult.SUSPEND) break;
                    if (turnResult == TurnResult.COMPACT) {
                        if (AgentRTProp.INSTANCE.getCompaction().isUsePipeline()) {
                            PipelineResult pr = CompactBridge.INSTANCE.runPostCheckCompaction(sessionId, modelId);
                            if (pr != null && pr.isFatal()) break;
                        } else {
                            SessionCompaction.INSTANCE.createCompactionTask(sessionId);
                        }
                    }
                } catch (Exception e) {
                    errored = true;
                    String stackTrace = e.toString();
                    if (e.getCause() != null) stackTrace += " | Cause: " + e.getCause().toString();
                    log.error("MainLoop exception for session {}: {}", sessionId, stackTrace, e);
                    GlobalBus.INSTANCE.broadcast("prompt_error", Map.of(
                            "type", "prompt_error",
                            "properties", Map.of("sessionID", sessionId, "error", e.getMessage(), "stackTrace", stackTrace)));
                    break;
                }
            }
            // 压缩过长的历史消息
            SessionCompaction.INSTANCE.prune(sessionId, MessageService.INSTANCE.getMessages(sessionId));
            triggerMemoryExtraction(sessionId);
            // 查找最终的非用户消息作为返回结果
            List<ChatMessage> finalMsgs = MessageService.INSTANCE.getMessages(sessionId);
            for (int i = finalMsgs.size() - 1; i >= 0; i--) {
                if (finalMsgs.get(i).getInfo().getMessageType() != ChatMsgType.USER) {
                    return finalMsgs.get(i);
                }
            }
            return null;
        } catch (Throwable e) {
            log.error(e.getMessage(), e);
             throw new IllegalStateException("Session " + sessionId + " queue interrupted");
        } finally {
            // 无论 STOP/COMPACT/SUSPEND/ERROR，都要释放互斥锁。
            stateEntry.busy.set(false); // 释放互斥锁
            synchronized (stateEntry) {
                stateEntry.notifyAll();
            } // 通知排队等待的线程
            // 保留 promptStates 条目，避免排队线程仍持有 stateEntry 时 requestAbort 误判 idle
            SessionStateTracker.INSTANCE.finish(sessionId); // 结束会话状态追踪
            // On error, prompt_error is already broadcast by the catch block inside the while loop.
            // On success, broadcast prompt.complete so frontend knows the full prompt cycle ended.
            if (!errored) {
                GlobalBus.INSTANCE.broadcast("prompt.complete", Map.of(
                        "type", "prompt.complete", "properties", Map.of("sessionID", sessionId)));
            }
        }
    }
    public Map<String, PromptStateEntry> getPromptStates() { return promptStates; }

    /** 会话结束后触发后台记忆提取(互斥检测) */
    private static void triggerMemoryExtraction(String sessionId) {
        try {
            if (MemoryService.INSTANCE == null) return;
            List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
            String userId = RequestCtx.currentUserId();
            if (userId == null) {
                com.winning.ihs.agentrt.base.model.Session session =
                    MapperHolder.INSTANCE.sessionMapper.getById(sessionId);
                userId = session != null && session.getUserId() != null ? session.getUserId() : "usr_default";
            }
            MemoryService.INSTANCE.triggerExtraction(sessionId, userId, "memory", msgs);
        } catch (Exception e) {
            log.warn("Memory extraction trigger failed for session {}: {}", sessionId, e.getMessage());
        }
    }

    /**
     * 与前端 end-turn 判定对齐：仅当「最后一条 user 之后已有终态 assistant」时收敛主循环。
     * 若仍有未回复的 user（含 execute_async 延迟入库的 synthetic user），不得因历史 assistant 提前退出。
     */
    static boolean shouldStopForTerminalAssistant(List<ChatMessage> msgs) {
        if (msgs == null || msgs.isEmpty()) return false;
        int lastUserIdx = -1;
        int lastAssistantIdx = -1;
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg == null || msg.getInfo() == null) continue;
            ChatMsgType type = msg.getInfo().getMessageType();
            if (lastAssistantIdx < 0 && type == ChatMsgType.ASSISTANT) {
                lastAssistantIdx = i;
            }
            if (lastUserIdx < 0 && type == ChatMsgType.USER) {
                lastUserIdx = i;
            }
            if (lastUserIdx >= 0 && lastAssistantIdx >= 0) break;
        }
        if (lastAssistantIdx < 0) return false;
        if (lastUserIdx > lastAssistantIdx) return false;
        MessageInfo info = msgs.get(lastAssistantIdx).getInfo();
        return isTerminalAssistantFinish(info.getFinish());
    }

    /** 与前端 isAssistantTurnComplete / MainLoop「完整回复」判定一致 */
    static boolean isTerminalAssistantFinish(String finish) {
        if (finish == null || finish.isBlank()) return false;
        return !finish.equals("tool-calls") && !finish.equals("unknown");
    }

    /** 若尾消息是未完成 assistant（仅 step-start 等），修复为 error，避免 UI 一直显示运行中。 */
    static boolean shouldRepairDanglingAssistant(List<ChatMessage> msgs) {
        if (msgs == null || msgs.isEmpty()) return false;
        ChatMessage tail = msgs.get(msgs.size() - 1);
        if (tail == null || tail.getInfo() == null) return false;
        MessageInfo info = tail.getInfo();
        if (info.getMessageType() != ChatMsgType.ASSISTANT) return false;
        return info.getFinish() == null || info.getFinish().isBlank();
    }

    private static void repairDanglingAssistant(List<ChatMessage> msgs, String sessionId) {
        ChatMessage tail = msgs.get(msgs.size() - 1);
        MessageInfo info = tail.getInfo();
        long now = System.currentTimeMillis();
        info.setFinish("error");
        info.setError("Recovered dangling assistant turn");
        info.setCompletedAt(now);
        info.setUpdatedAt(now);
        MessageService.INSTANCE.updateMessage(info);
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("info", info);
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", "message.updated");
        event.put("properties", props);
        GlobalBus.INSTANCE.broadcast("message.updated", event);
        log.warn("Recovered dangling assistant turn for session {}, message={}", sessionId, info.getId());
    }
}