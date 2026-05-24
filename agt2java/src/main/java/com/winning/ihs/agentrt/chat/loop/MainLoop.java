package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.chat.dispatch.EnsureSessionTitle;
import com.winning.ihs.agentrt.chat.input.EnsureTitleInput;
import com.winning.ihs.agentrt.chat.input.CompactionTaskInput;
import com.winning.ihs.agentrt.chat.input.RunMainTurnInput;
import com.winning.ihs.agentrt.chat.input.OverflowCreateInput;
import com.winning.ihs.agentrt.chat.input.RunSubtaskInput;
import com.winning.ihs.agentrt.chat.state.PromptState;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ProviderConfig;
import com.winning.ihs.agentrt.sess.flow.SessionCompaction;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
/**
 * 主循环入口 — 对应 TS session/prompt/one/MainLoop.ts。
 *
 * 负责会话的完整推理循环，包括：
 * - 消息状态解析（lastUser、lastAssistant、lastFinished）
 * - 子任务分支（SUBTASK）
 * - 上下文压缩分支（COMPACT）
 * - 溢出处理分支（Overflow）
 * - 正常轮次执行分支（Normal turn）
 */
public class MainLoop {
    private static final Logger log = LoggerFactory.getLogger(MainLoop.class); // 日志器
    private static final SessionMsgStore sessionMessageStore = new SessionMsgStore(); // 会话消息存储
    private static final Set<String> memoryFlushedSessions = new java.util.HashSet<>(); // 已执行内存刷写的会话集合

    /** 获取或创建会话消息列表 */
    public static List<ChatMessage> getOrCreateSessionMessages(String sessionId) {
        return sessionMessageStore.getOrCreateSessionMessages(sessionId);
    }
    /** 获取会话消息（只读） */
    public static List<ChatMessage> getMessages(String sessionId) {
        return sessionMessageStore.getMessages(sessionId);
    }
    /** 获取消息存储原始 Map */
    public static Map<String, List<ChatMessage>> getMessageStore() {
        return sessionMessageStore.getMessageStore();
    }
    /**
     * 主循环入口 — 获取互斥锁后进入推理循环。
     *
     * 循环逻辑：每轮解析消息状态，根据分支类型（子任务/压缩/溢出/正常轮次）执行不同路径，
     * 直到获得完整回复或遇到错误时退出。
     */
    public static LoopResult loop(String sessionId) {
        boolean acquired = PromptState.start(sessionId); // 获取互斥锁
        if (!acquired) {
            log.warn("Session {} is already busy, cannot start new loop", sessionId);
            throw new IllegalStateException("Session " + sessionId + " is already busy");
        }
        try {
            int step = 0; // 轮次计数
            while (true) {
                SessionStateTracker.INSTANCE.start(sessionId); // 标记会话活跃
                log.info("loop", Map.of("step", step, "sessionID", sessionId));
                // 获取当前会话消息
                List<ChatMessage> msgs = new ArrayList<>(
                        sessionMessageStore.getMessageStore().getOrDefault(sessionId, List.of()));
                // 反向遍历查找最近的关键消息
                MessageInfo lastUser = null; // 最近的用户消息
                MessageInfo lastAssistant = null; // 最近的助手消息
                MessageInfo lastFinished = null; // 最近已完成的助手消息
                List<MessagePart> tasks = new ArrayList<>(); // 待处理的任务列表
                for (int i = msgs.size() - 1; i >= 0; i--) {
                    ChatMessage msg = msgs.get(i);
                    MessageInfo info = msg.getInfo();
                    if (lastUser == null && info.getMessageType() == ChatMsgType.USER) lastUser = info;
                    if (lastAssistant == null && info.getMessageType() == ChatMsgType.ASSISTANT) lastAssistant = info;
                    if (lastFinished == null && info.getMessageType() == ChatMsgType.ASSISTANT && info.getFinish() != null) {
                        lastFinished = info;
                    }
                    if (lastUser != null && lastFinished != null) break;
                    if (lastFinished == null) {
                        for (MessagePart part : msg.getParts()) {
                            if (part.getType() == MsgPartType.COMPACT
                                    || part.getType() == MsgPartType.SUBTASK) {
                                tasks.add(part);
                            }
                        }
                    }
                }
                if (lastUser == null) { // 无用户消息则退出
                    log.error("No user message found in session {}", sessionId);
                    break;
                }
                // 检查是否有完整的助手回复
                if (lastAssistant != null) {
                    String finish = lastAssistant.getFinish();
                    if (finish != null && !finish.equals("tool-calls") && !finish.equals("unknown")) {
                        int lastUserIdx = -1, lastAssistantIdx = -1;
                        for (int i = 0; i < msgs.size(); i++) {
                            if (msgs.get(i).getInfo() == lastUser) lastUserIdx = i;
                            if (msgs.get(i).getInfo() == lastAssistant) lastAssistantIdx = i;
                        }
                        if (lastAssistantIdx > lastUserIdx) { // 助手回复在用户消息之后，说明完成
                            log.info("exiting loop", Map.of("sessionID", sessionId));
                            break;
                        }
                    }
                }
                step++; // 递增轮次
                // 第一轮时生成会话标题
                if (step == 1) {
                    String lastUserModelId = lastUser.getModelID() != null ? lastUser.getModelID()
                            : ChatModelFactory.INSTANCE.getDefaultModelId();
                    String lastUserProviderId = lastUser.getProviderID() != null
                            ? lastUser.getProviderID()
                            : resolveProviderId(lastUserModelId);
                    EnsureTitleInput titleInput = new EnsureTitleInput(sessionId);
                    titleInput.history = msgs;
                    titleInput.modelID = lastUserModelId;
                    titleInput.providerID = lastUserProviderId;
                    EnsureSessionTitle.ensureTitle(titleInput);
                }
                String modelId = lastUser.getModelID() != null ? lastUser.getModelID()
                        : ChatModelFactory.INSTANCE.getDefaultModelId(); // 解析模型 ID
                String providerId = resolveProviderId(modelId); // 解析 Provider ID
                MessagePart task = tasks.isEmpty() ? null : tasks.remove(tasks.size() - 1); // 取最近的任务
                // 分支 A：子任务
                if (task != null && task.getType() == MsgPartType.SUBTASK) {
                    RunSubtaskInput subtaskInput = new RunSubtaskInput(sessionId);
                    subtaskInput.lastUser = lastUser;
                    subtaskInput.task = task;
                    subtaskInput.modelID = modelId;
                    subtaskInput.providerID = providerId;
                    subtaskInput.msgs = msgs;
                    LoopSubtask.runSubtask(subtaskInput);
                    continue;
                }
                // 分支 B：上下文压缩
                if (task != null && task.getType() == MsgPartType.COMPACT) {
                    CompactionTaskInput compactionInput = new CompactionTaskInput(sessionId);
                    compactionInput.lastUser = lastUser;
                    compactionInput.msgs = msgs;
                    compactionInput.task = task;
                    CompactResult compactionResult = LoopCompact.runCompactionTask(compactionInput);
                    if (compactionResult == CompactResult.STOP) break;
                    continue;
                }
                // 分支 C：溢出处理
                if (task == null && lastFinished != null && !Boolean.TRUE.equals(lastFinished.getSummary())) {
                    if (SessionCompaction.INSTANCE.isOverflow(sessionId, lastFinished, modelId)) {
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
                String agentName = effectiveAgent(sessionId); // 解析有效的 agent 名称
                RunMainTurnInput turnInput = new RunMainTurnInput(sessionId);
                turnInput.step = step;
                turnInput.lastUser = lastUser;
                turnInput.lastFinished = lastFinished;
                turnInput.msgs = msgs;
                turnInput.modelID = modelId;
                turnInput.providerID = providerId;
                turnInput.agentName = agentName;
                TurnResult turnResult = LoopTurn.runMainTurn(turnInput);
                if (turnResult == TurnResult.STOP) break;
                if (turnResult == TurnResult.SUSPEND) break;
                if (turnResult == TurnResult.COMPACT) {
                    SessionCompaction.INSTANCE.createCompactionTask(sessionId);
                    continue;
                }
            }
            SessionCompaction.INSTANCE.prune(sessionId,
                    sessionMessageStore.getMessageStore().getOrDefault(sessionId, List.of()));
            List<ChatMessage> finalMsgs = sessionMessageStore.getMessageStore().getOrDefault(sessionId, List.of());
            for (int i = finalMsgs.size() - 1; i >= 0; i--) {
                if (finalMsgs.get(i).getInfo().getMessageType() != ChatMsgType.USER) {
                    PromptState.resolveCallbacks(sessionId, finalMsgs.get(i));
                    return new LoopResult(finalMsgs.get(i));
                }
            }
            return new LoopResult(null);
        } finally {
            PromptState.cancel(sessionId);
            SessionStateTracker.INSTANCE.finish(sessionId);
        }
    }
    /** 解析有效的 agent 名称 — 从消息历史中查找最近的用户 agent，默认用配置中的默认 agent */
    static String effectiveAgent(String sessionId) {
        List<ChatMessage> msgs = sessionMessageStore.getMessages(sessionId);
        for (int i = msgs.size() - 1; i >= 0; i--) {
            if (msgs.get(i).getInfo().getMessageType() == ChatMsgType.USER &&
                    msgs.get(i).getInfo().getAgent() != null) {
                return msgs.get(i).getInfo().getAgent();
            }
        }
        return AgentRTProp.INSTANCE.getDefaultAgent();
    }
    /** 根据模型 ID 解析 Provider ID — 在启用 Provider 中查找包含该模型 ID 的配置 */
    public static String resolveProviderId(String modelId) {
        for (String providerId : AgentRTProp.INSTANCE.getEnabledProviders()) {
            ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
            if (config != null) {
                for (ProviderConfig.ModelConfig modelConfig : config.getModels().values()) {
                    if (modelConfig.getId().equals(modelId) || modelConfig.getId().contains(modelId)) {
                        return providerId;
                    }
                }
            }
        }
        return AgentRTProp.INSTANCE.getEnabledProviders().stream().findFirst().orElse("wxp-dashscope");
    }
}
