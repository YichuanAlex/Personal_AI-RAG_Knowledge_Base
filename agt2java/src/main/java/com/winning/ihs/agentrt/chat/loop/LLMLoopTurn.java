package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.compact.PipelineResult;
import com.winning.ihs.agentrt.chat.core.PromptTemplate;
import com.winning.ihs.agentrt.chat.core.SystemPromptBuilder;
import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.chat.input.RunMainTurnInput;
import com.winning.ihs.agentrt.chat.input.SessionProcessInput;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;

import java.util.*;

/**
 * 正常轮次执行 — 对应 TS LoopTurn.ts 1:1。
 *
 * 智能体解析委托 AgentTurnSetup，消息构建委托 TurnPromptBuilder，
 * 守卫 nudge 委托 TurnGuardRunner。
 */
public class LLMLoopTurn {
    private static final Logger log = LoggerFactory.getLogger(LLMLoopTurn.class);

    /** 运行一次正常的 LLM 轮次 — 对应 TS LoopTurn.runMainTurn(input)。 */
    public static MainTurnResult runMainTurn(RunMainTurnInput input) {
        String sessionId = input.sessionID;
        int step = input.step;
        List<ChatMessage> msgs = input.msgs;
        MessageInfo lastUser = input.lastUser;
        String modelId = input.modelID;
        String providerId = input.providerID;
        String agentName = input.agentName;

        // 1. 解析 agent + template + tools
        AgentTurnSetup.AgentSetupResult setup = AgentTurnSetup.resolve(agentName, sessionId, modelId, providerId);
        AgentInfo agent = setup.agent();
        PromptTemplate template = setup.template();

        // PRE_CHECK: Turn 开始前检测并压缩
        PipelineResult preCheckResult = CompactBridge.INSTANCE.runPreCheckIfNeeded(sessionId, modelId);
        if (preCheckResult != null && preCheckResult.isFatal()) {
            log.warn("[PRE_CHECK] Compaction pipeline returned fatal for session {}, stopping turn", sessionId);
            return MainTurnResult.STOP;
        }

        boolean usePipeline = AgentRTProp.INSTANCE.getCompaction().isUsePipeline();
        List<ChatMessage> promptMsgs = usePipeline
                ? CompactService.INSTANCE.getLLMMessages(sessionId)
                : msgs;
        AgentTurnSetup.insertAgentSwitchReminder(input, agentName, agent, promptMsgs);

        // 2. 创建 assistant message
        String parentID = lastUser != null ? lastUser.getId() : "";
        ChatMessage assistantMessage = MessageCreate.createAssistantMessage(sessionId, modelId, providerId);
        assistantMessage.getInfo().setParentId(parentID);
        assistantMessage.getInfo().setAgent(agentName);
        assistantMessage.getInfo().setModelID(modelId);
        assistantMessage.getInfo().setProviderID(providerId);
        assistantMessage.getInfo().setDirectory(Instance.directory());
        MessageService.INSTANCE.addMessage(sessionId, assistantMessage);
        broadcastMessageCreated(assistantMessage);

        // 3-4. ProcessorContext
        List<ToolCallback> toolCallbacks = setup.toolCallbacks();
        ProcessorContext ctx = new ProcessorContext(assistantMessage, sessionId, modelId, providerId, GlobalBus.INSTANCE);
        ctx.setReplacer(input.replacer);

        // 5. ChatModel
        ChatModel chatModel = ChatModelFactory.INSTANCE.getChatModel(providerId);

        // 6-7. 构建 AI messages
        List<String> systemSegments = SystemPromptBuilder.buildSystemPromptSegments(template, modelId, input.extraSystemPrompt);
        TurnPromptBuilder.PromptBuildResult promptBuild = TurnPromptBuilder.build(
                systemSegments, promptMsgs, sessionId, step, modelId, input.extraSystemPrompt);

        // 8. 处理流
        SessionProcessInput processInput = new SessionProcessInput(
                ctx, promptBuild.aiMessages(), toolCallbacks, chatModel, modelId, sessionId);
        AfterLoopResult result = SessionProcessor.process(processInput);

        // 9. Plan/Todo nudge guards
        String userText = TurnPromptBuilder.userTextFrom(promptMsgs, lastUser);
        if (userText.isBlank()) {
            userText = TurnPromptBuilder.lastUserTextInSession(sessionId);
        }
        TurnGuardRunner.GuardResult guardResult = TurnGuardRunner.runNudges(
                sessionId, agentName, assistantMessage, ctx, result, processInput, userText);
        result = guardResult.afterLoopResult();

        // 10. 持久化
        persistAssistantMessage(assistantMessage);

        // 11. 结果映射（if-else 避免 switch-map 合成类）
        if (result == AfterLoopResult.STOP) {
            return MainTurnResult.STOP;
        } else if (result == AfterLoopResult.COMPACT) {
            return MainTurnResult.COMPACT;
        } else if (result == AfterLoopResult.SUSPEND) {
            return MainTurnResult.SUSPEND;
        } else {
            return MainTurnResult.CONTINUE;
        }
    }

    // ===== Helpers =====

    private static void broadcastMessageCreated(ChatMessage assistantMessage) {
        Map<String, Object> messageProperties = new LinkedHashMap<>();
        messageProperties.put("info", assistantMessage.getInfo());
        Map<String, Object> messageEvent = new LinkedHashMap<>();
        messageEvent.put("type", "message.updated");
        messageEvent.put("properties", messageProperties);
        GlobalBus.INSTANCE.broadcast("message.updated", messageEvent);
    }

    private static void persistAssistantMessage(ChatMessage assistantMessage) {
        MessageService.INSTANCE.updateMessage(assistantMessage.getInfo());
        for (MessagePart part : new ArrayList<>(assistantMessage.getParts())) {
            if (MapperHolder.INSTANCE.messageMapper.getPartRow(part.getId()) == null) {
                MessageService.INSTANCE.addPart(part);
            } else {
                MessageService.INSTANCE.updatePart(part);
            }
        }
    }
}