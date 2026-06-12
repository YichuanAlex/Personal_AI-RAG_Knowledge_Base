package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentRegistry;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeBinder;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.compact.EntryPoint;
import com.winning.ihs.agentrt.chat.compact.PipelineResult;
import com.winning.ihs.agentrt.chat.input.CompactionTaskInput;
import com.winning.ihs.agentrt.chat.input.RunMainTurnInput;
import com.winning.ihs.agentrt.chat.input.OverflowCreateInput;
import com.winning.ihs.agentrt.chat.input.RunSubtaskInput;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.sess.flow.SessionCompaction;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 轮次路由器 — 根据任务类型路由到对应分支执行。
 * 负责子任务、上下文压缩、溢出处理、正常轮次四条路径。
 */
public class MainTurnRouter {
    private static final Logger log = LoggerFactory.getLogger(MainTurnRouter.class);
    private final Set<String> memoryFlushedSessions;

    public MainTurnRouter(Set<String> memoryFlushedSessions) {
        this.memoryFlushedSessions = memoryFlushedSessions;
    }

    /** 根据任务类型路由到对应分支，无任务则执行正常轮次 */
    boolean routeTask(String sessionId, PromptStateEntry stateEntry,
                      String extraSystemPrompt, int step, String agentName,
                      MessageInfo lastUser, MessageInfo lastFinished,
                      List<ChatMessage> msgs, String modelId, String providerId,
                      MessagePart task) {
        // 分支 A：子任务处理
        if (task != null && task.getType() == MsgPartType.SUBTASK) {
            log.info("Processing subtask for session {}", sessionId);
            RunSubtaskInput subtaskInput = new RunSubtaskInput(sessionId);
            subtaskInput.lastUser = lastUser;
            subtaskInput.task = task;
            subtaskInput.modelID = modelId;
            subtaskInput.providerID = providerId;
            subtaskInput.msgs = msgs;
            subtaskInput.depth = stateEntry.depth + 1;
            LoopSubtask.runSubtask(subtaskInput);
            return false;
        }
        // 分支 B：上下文压缩
        if (task != null && task.getType() == MsgPartType.COMPACT) {
            return runCompactionBranch(sessionId, lastUser, msgs, task, modelId);
        }
        // 分支 C：溢出处理
        if (task == null && lastFinished != null && !Boolean.TRUE.equals(lastFinished.getSummary())) {
            if (SessionCompaction.INSTANCE.isOverflow(sessionId, lastFinished, modelId)) {
                log.info("Overflow detected for session {}", sessionId);
                OverflowCreateInput overflowInput = new OverflowCreateInput(sessionId);
                overflowInput.lastUser = lastUser;
                overflowInput.lastFinished = lastFinished;
                overflowInput.modelID = modelId;
                overflowInput.providerID = providerId;
                overflowInput.msgs = msgs;
                LoopCompact.runOverflowFlushAndCreate(overflowInput, memoryFlushedSessions);
                return false;
            }
        }
        // 分支 D：正常轮次执行
        return runNormalTurn(sessionId, extraSystemPrompt, step, agentName,
                lastUser, lastFinished, msgs, modelId, providerId);
    }

    /** 分支 B 实现：上下文压缩（支持 Pipeline 和传统模式） */
    private boolean runCompactionBranch(String sessionId, MessageInfo lastUser,
                                         List<ChatMessage> msgs, MessagePart task, String modelId) {
        if (AgentRTProp.INSTANCE.getCompaction().isUsePipeline()) {
            log.info("Processing compaction via pipeline for session {}", sessionId);
            List<ChatMessage> llmMsgs = CompactService.INSTANCE.getLLMMessages(sessionId);
            PipelineResult pr = CompactBridge.INSTANCE.runPipeline(
                    sessionId, llmMsgs, modelId, EntryPoint.POST_CHECK);
            if (pr != null && pr.isFatal()) return true;
            return false;
        }
        log.info("Processing compaction for session {}", sessionId);
        CompactionTaskInput compactionInput = new CompactionTaskInput(sessionId);
        compactionInput.lastUser = lastUser;
        compactionInput.msgs = msgs;
        compactionInput.task = task;
        CompactResult cr = LoopCompact.runCompactionTask(compactionInput);
        return cr == CompactResult.STOP;
    }

    /** 分支 D 实现：正常 LLM 轮次执行与结果处理 */
    private boolean runNormalTurn(String sessionId, String extraSystemPrompt, int step,
                                   String agentName, MessageInfo lastUser, MessageInfo lastFinished,
                                   List<ChatMessage> msgs, String modelId, String providerId) {
        log.info("Running normal turn (step {}) for session {}", step, sessionId);
        GlobalBus.INSTANCE.broadcast("prompt.turn", Map.of(
                "type", "prompt.turn", "properties", Map.of("sessionID", sessionId, "step", step)));

        RunMainTurnInput turnInput = new RunMainTurnInput(sessionId);
        turnInput.step = step;
        turnInput.lastUser = lastUser;
        turnInput.lastFinished = lastFinished;
        turnInput.msgs = msgs;
        turnInput.modelID = modelId;
        turnInput.providerID = providerId;
        turnInput.agentName = agentName;
        DgSpaceRuntimeBinder.bindForAgentName(turnInput.agentName);
        turnInput.extraSystemPrompt = extraSystemPrompt;

        MainTurnResult turnResult = LLMLoopTurn.runMainTurn(turnInput);
        log.info("Turn result for session {}: {}", sessionId, turnResult);

        if (turnResult == MainTurnResult.STOP) return true;
        if (turnResult == MainTurnResult.SUSPEND) return true;
        if (turnResult == MainTurnResult.COMPACT) {
            if (AgentRTProp.INSTANCE.getCompaction().isUsePipeline()) {
                PipelineResult pr = CompactBridge.INSTANCE.runPostCheckCompaction(sessionId, modelId);
                if (pr != null && pr.isFatal()) return true;
            } else {
                SessionCompaction.INSTANCE.createCompactionTask(sessionId);
            }
        }
        return false;
    }

    /** 检查最后一条 assistant 消息是否构成完整回复（含 agent 匹配校验） */
    boolean checkReplyComplete(List<ChatMessage> msgs, MessageInfo lastUser, MessageInfo lastFinished) {
        if (lastFinished == null) return false;
        if (!LoopStateHelper.isTerminalAssistantFinish(lastFinished.getFinish())) return false;

        int lastUserIdx = -1, lastFinishedIdx = -1;
        for (int i = 0; i < msgs.size(); i++) {
            if (msgs.get(i).getInfo() == lastUser) lastUserIdx = i;
            if (msgs.get(i).getInfo() == lastFinished) lastFinishedIdx = i;
        }
        if (lastFinishedIdx <= lastUserIdx) return false;

        // agent 匹配检查：不同 agent 的 assistant 消息不视为当前 user 消息的回复
        String userAgent = lastUser.getAgent();
        String assistantAgent = lastFinished.getAgent();
        if (userAgent != null && assistantAgent != null && !userAgent.equals(assistantAgent)) {
            log.info("Assistant agent ({}) differs from user agent ({}) for session {}, not a complete reply",
                    assistantAgent, userAgent, lastUser.getSessionId());
            return false;
        }
        if (userAgent == null || assistantAgent == null) {
            log.info("Agent info missing (user={}, assistant={}) for session {}, not a complete reply",
                    userAgent, assistantAgent, lastUser.getSessionId());
            return false;
        }
        return true;
    }

    /** 检查步数是否超过 agent 配置的上限，超限返回 false */
    boolean checkStepLimit(String sessionId, int step, String agentName) {
        AgentInfo agentInfo = AgentRegistry.get(agentName);
        if (agentInfo != null && agentInfo.getSteps() != null) {
            int maxTurns = agentInfo.getSteps();
            if (step > maxTurns) {
                log.warn("Session {} exceeded max turns {} for agent '{}', stopping loop",
                        sessionId, maxTurns, agentName);
                return false;
            }
        }
        return true;
    }

    /** 解析当前 agent 名称 */
    static String resolveCurrentAgent(MessageInfo lastUser, String sessionId) {
        return lastUser.getAgent() != null && !lastUser.getAgent().isBlank()
                ? lastUser.getAgent() : AgentResolver.effectiveAgent(sessionId);
    }
}
