package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.service.*;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.compact.PipelineResult;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.avatar.AvatarHelper;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.chat.input.RunMainTurnInput;
import com.winning.ihs.agentrt.chat.input.SessionProcessInput;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.chat.core.PromptTemplate;
import com.winning.ihs.agentrt.chat.core.SystemPromptBuilder;
import com.winning.ihs.agentrt.chat.core.ToolResolver;
import com.winning.ihs.agentrt.chat.core.ToolResolveResult;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.msg.convert.MessageConverter;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;

import java.util.*;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartBuilder;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

/**
    * 正常轮次执行
    * 系统提示构建已分离到 SystemPromptBuilder，工具解析已分离到 ToolResolver
 */
public class LLMLoopTurn {

    private static final Logger log = LoggerFactory.getLogger(LLMLoopTurn.class);

    /**
        * 运行一次正常的 LLM 轮次
     */
    public static TurnResult runMainTurn(RunMainTurnInput input) {
        String sessionId = input.sessionID;
        int step = input.step;
        List<ChatMessage> msgs = input.msgs;
        MessageInfo lastUser = input.lastUser;
        String modelId = input.modelID;
        String providerId = input.providerID;
        String agentName = input.agentName;

        // 1. 解析 agent
        AgentInfo agent = AgentService.INSTANCE.getAgent(agentName);
        if (agent == null) agent = AgentService.INSTANCE.getDefaultAgent();
        log.info("loop-turn-agent-resolution requestedAgent={} resolved={} isDefault={} promptLength={} hasAvatar={} userId={}",
                agentName,
                agent != null ? agent.getName() : "null",
                agent != null && !agent.getName().equals(agentName),
                agent != null && agent.getPrompt() != null ? agent.getPrompt().length() : 0,
                AvatarHelper.isAvatar(agent),
                RequestCtx.currentUserId());
        PromptTemplate template = getPromptTemplate(agentName, agent, sessionId);

        // PRE_CHECK: Turn 开始前检测并压缩（在创建 assistant 消息之前）
        PipelineResult preCheckResult = CompactBridge.INSTANCE.runPreCheckIfNeeded(sessionId, modelId);
        if (preCheckResult != null && preCheckResult.isFatal()) {
            log.warn("[PRE_CHECK] Compaction pipeline returned fatal for session {}, stopping turn", sessionId);
            return TurnResult.STOP;
        }

        boolean usePipeline = AgentRTProp.INSTANCE.getCompaction().isUsePipeline();
        List<ChatMessage> promptMsgs = usePipeline
                ? CompactService.INSTANCE.getLLMMessages(sessionId)
                : msgs;

        insertAgentSwitchReminder(input, agentName, agent, promptMsgs);

        // 2. 创建 assistant message
        String parentID = lastUser != null ? lastUser.getId() : "";
        ChatMessage assistantMessage = MessageCreate.createAssistantMessage(sessionId, modelId, providerId);
        assistantMessage.getInfo().setParentId(parentID);
        assistantMessage.getInfo().setAgent(agentName);
        assistantMessage.getInfo().setModelID(modelId);
        assistantMessage.getInfo().setProviderID(providerId);
        assistantMessage.getInfo().setDirectory(Instance.directory());
        //List<ChatMessage> sessionMsgs = MessageService.INSTANCE.getOrCreateSessionMessages(sessionId);
        MessageService.INSTANCE.addMessage(sessionId, assistantMessage);
        Map<String, Object> messageProperties = new LinkedHashMap<>();
        messageProperties.put("info", assistantMessage.getInfo());
        Map<String, Object> messageEvent = new LinkedHashMap<>();
        messageEvent.put("type", "message.updated");
        messageEvent.put("properties", messageProperties);
        GlobalBus.INSTANCE.broadcast("message.updated", messageEvent);

        // 3. 解析工具
        long toolResolveStart = System.nanoTime();
        ToolResolveResult toolResult = ToolResolver.resolveToolCallbacksWithMeta(
                agent, template, PromptService.INSTANCE.getBuiltinToolCallbacks());
        List<ToolCallback> toolCallbacks = toolResult.callbacks();
        log.info("loop-turn-tool-resolve durationMs={} mcpTools={} mcpSearchMode={} callbacks={}",
                (System.nanoTime() - toolResolveStart) / 1_000_000L,
                toolResult.mcpToolCount(),
                toolResult.mcpSearchMode(),
                toolCallbacks.size());

        // 4. 创建 ProcessorContext
        ProcessorContext ctx = new ProcessorContext(assistantMessage, sessionId, modelId, providerId, GlobalBus.INSTANCE);
        ctx.setReplacer(input.replacer);

        // 5. 获取 ChatModel
        ChatModel chatModel = ChatModelFactory.INSTANCE.getChatModel(providerId);

        // 6. 构建系统提示（分段独立 system message）
        long systemPromptStart = System.nanoTime();
        List<String> systemSegments = SystemPromptBuilder.buildSystemPromptSegments(
                template, modelId, input.extraSystemPrompt, toolResult);
        log.info("loop-turn-system-prompt durationMs={} segments={}",
                (System.nanoTime() - systemPromptStart) / 1_000_000L, systemSegments.size());

        // 7. 构建 prompt 消息
        List<Message> aiMessages = new ArrayList<>();
        for (String segment : systemSegments) {
            if (segment != null && !segment.isBlank()) {
                aiMessages.add(new SystemMessage(segment));
            }
        }
        aiMessages.addAll(MessageConverter.toModelMessages(promptMsgs));

        // Memory preload (step 1 only)
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (step == 1 && props.getMemory().isEnabled() && props.getMemory().getPreload().isEnabled()) {
            String preloadText = loadMemoryPreload(sessionId);
            log.info("Memory preload result: length={}, content={}", preloadText != null ? preloadText.length() : 0,
                preloadText != null && preloadText.length() > 200 ? preloadText.substring(0, 200) + "..." : preloadText);
            if (preloadText != null && !preloadText.isEmpty()) {
                aiMessages.add(new SystemMessage(preloadText));
            }
        }

        // Reminders
        if (step > 1 && step % 5 == 0) {
            String reminder = SystemPromptBuilder.buildReminder(modelId);
            aiMessages.add(new SystemMessage(reminder));
        }

        // 8. 处理流
        SessionProcessInput processInput = new SessionProcessInput(
                ctx, aiMessages, toolCallbacks, chatModel, modelId, sessionId);
        AfterLoopResult result = SessionProcessor.process(processInput);

        String userText = userTextFrom(promptMsgs, lastUser);
        if (userText.isBlank()) {
            userText = lastUserTextInSession(sessionId);
        }
        String planAgentKey = assistantMessage.getInfo().getAgent() != null
                ? assistantMessage.getInfo().getAgent() : agentName;
        String rememberedOriginAgent = PlanTransitionStore.peekOriginAgent(sessionId);
        boolean enteredViaPlanEnter = rememberedOriginAgent != null && !rememberedOriginAgent.isBlank();
        if (PlanTurnGuard.isPlanAgent(planAgentKey)
                && enteredViaPlanEnter
                && !ctx.isSuspended()
                && result != AfterLoopResult.SUSPEND
                && !PlanTurnGuard.isConversationalOnly(userText)
                && !PlanTurnGuard.hasSuccessfulTodoWrite(assistantMessage)
                && ctx.getPlanTodoNudgeCount() < PlanTurnGuard.maxTodoNudgesPerTurn()) {
            String lang = AgentRTProp.INSTANCE.getLanguage() == null ? "en" : AgentRTProp.INSTANCE.getLanguage();
            log.info("Plan turn missing todo_add for session {}, running one finalize pass (nudgeCount={})",
                    sessionId, ctx.getPlanTodoNudgeCount());
            ctx.incrementPlanTodoNudgeCount();
            ctx.setNudgeMessage(new UserMessage(PlanTurnGuard.todoDeliverableReminder(lang)));
            assistantMessage.getInfo().setFinish(null);
            result = SessionProcessor.process(processInput);
        }

        String lang = AgentRTProp.INSTANCE.getLanguage() == null ? "en" : AgentRTProp.INSTANCE.getLanguage();
        TodoTurnGuard.ExecutionPrompt executionPrompt = TodoTurnGuard.parseExecutionPrompt(userText);
        if (executionPrompt != null
                && !ctx.isSuspended()
                && result != AfterLoopResult.SUSPEND
                && TodoTurnGuard.shouldNudgeForPrematureBatchCompletion(
                        sessionId, userText, assistantMessage, ctx.isSuspended(), ctx.getTodoExecutionNudgeCount())) {
            log.info("Todo execution turn claimed batch completion prematurely for session {}, nudgeCount={}",
                    sessionId, ctx.getTodoExecutionNudgeCount());
            ctx.incrementTodoExecutionNudgeCount();
            ctx.setNudgeMessage(new UserMessage(
                    TodoTurnGuard.prematureBatchCompletionReminder(lang, executionPrompt)));
            assistantMessage.getInfo().setFinish(null);
            result = SessionProcessor.process(processInput);
        }

        if (executionPrompt != null
                && !ctx.isSuspended()
                && TodoTurnGuard.isSuccessfulExecutionFinish(assistantMessage.getInfo().getFinish(), ctx.isSuspended())
                && executionPrompt.todoContent() != null
                && !executionPrompt.todoContent().isBlank()) {
            SessionTodo.UpdateResult completion = TodoTurnGuard.tryCompleteMatchingInProgressTodo(
                    sessionId, executionPrompt.todoContent());
            if (completion.isOk()) {
                log.info("Todo execution end-turn safety net marked in_progress todo completed for session {}",
                        sessionId);
            } else if (!"no in_progress todo".equals(completion.getError())
                    && !"in_progress content mismatch".equals(completion.getError())) {
                log.warn("Todo execution end-turn safety net skipped for session {}: {}",
                        sessionId, completion.getError());
            }
        }

        // 9. 持久化 assistant message 更新
        MessageService.INSTANCE.updateMessage(assistantMessage.getInfo());
        for (MessagePart part : new ArrayList<>(assistantMessage.getParts())) {
            if (MapperHolder.INSTANCE.messageMapper.getPartRow(part.getId()) == null) {
                MessageService.INSTANCE.addPart(part);
            } else {
                MessageService.INSTANCE.updatePart(part);
            }
        }

        return switch (result) {
            case STOP -> TurnResult.STOP;
            case COMPACT -> TurnResult.COMPACT;
            case SUSPEND -> TurnResult.SUSPEND;
            default -> TurnResult.CONTINUE;
        };
    }

    // ===== Helpers =====

    private static PromptTemplate getPromptTemplate(String agentName, AgentInfo agentInfo, String sessionId) {
        if (agentInfo == null) {
            agentInfo = AgentService.INSTANCE.getAgent(agentName);
        }
        if (agentInfo != null && agentInfo.getPrompt() != null) {
            PromptTemplate template = PromptTemplate.fromContent(agentName, agentInfo.getPrompt());
            applyAgentToolAllowList(template, agentInfo, sessionId);
            return template;
        }
        return PromptTemplate.defaultAsk();
    }

    private static void insertAgentSwitchReminder(RunMainTurnInput input, String agentName, AgentInfo agent, List<ChatMessage> msgs) {
        MessageInfo lastFinished = input.lastFinished;
        if (lastFinished == null || lastFinished.getAgent() == null || lastFinished.getAgent().equals(agentName)) {
            return;
        }
        ChatMessage lastUserMsg = null;
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg.getInfo() != null && msg.getInfo().getMessageType() == ChatMsgType.USER) {
                lastUserMsg = msg;
                break;
            }
        }
        if (lastUserMsg == null) return;

        StringBuilder reminder = new StringBuilder();
        reminder.append("<system-reminder>\n");
        reminder.append("The active agent has changed from \"").append(lastFinished.getAgent())
                .append("\" to \"").append(agentName).append("\".\n");
        reminder.append("You are now acting as the new agent. Follow YOUR system instructions and personality — do NOT continue the previous agent's persona, tone, or behavior.\n");
        if (!AvatarHelper.isAvatar(agent)) {
            reminder.append("You are a regular agent without avatar personality customization. Use your own configured prompt and identity.\n");
        }
        reminder.append("</system-reminder>");

        MessagePart reminderPart = new MsgPartBuilder()
                .type(MsgPartType.TEXT)
                .id(Identifier.ascending("part"))
                .messageID(lastUserMsg.getInfo().getId())
                .sessionID(input.sessionID)
                .text(reminder.toString())
                .synthetic(true)
                .build();
        List<MessagePart> parts = lastUserMsg.getParts();
        try {
            parts.add(reminderPart);
        } catch (UnsupportedOperationException e) {
            List<MessagePart> mutable = new ArrayList<>(parts);
            mutable.add(reminderPart);
            lastUserMsg.setParts(mutable);
        }
    }

    /** Plan 等智能体在 AgentInfo.tools.allow 中声明白名单，需同步到 PromptTemplate.enabledTools */
    private static void applyAgentToolAllowList(PromptTemplate template, AgentInfo agentInfo, String sessionId) {
        if (template == null || agentInfo == null || agentInfo.getTools() == null) {
            return;
        }
        List<String> allow = agentInfo.getTools().getAllow();
        if (allow == null || allow.isEmpty() || allow.contains("*")) {
            return;
        }
        List<String> enabledTools = new ArrayList<>(allow);
        // 手动切到 plan 智能体（无 plan_enter 记录）时，不向模型暴露 plan_exit
        // 退出规划由“切换到非 plan 智能体”承载
        if ("plan".equalsIgnoreCase(agentInfo.getName())) {
            String originAgent = PlanTransitionStore.peekOriginAgent(sessionId);
            boolean enteredViaPlanEnter = originAgent != null && !originAgent.isBlank();
            if (!enteredViaPlanEnter) {
                enabledTools.removeIf(t -> "plan_exit".equalsIgnoreCase(t));
                // 手动 Plan 以自然对话为主，避免 ask_question/question 把会话挂成“等待答题表单”
                enabledTools.removeIf(t -> "ask_question".equalsIgnoreCase(t));
                enabledTools.removeIf(t -> "question".equalsIgnoreCase(t));
            }
        }
        if (!"plan".equalsIgnoreCase(agentInfo.getName())) {
            for (String bridge : AgentResourceAllow.MCP_BUILTIN_BRIDGE_TOOLS) {
                if (!enabledTools.contains(bridge)) {
                    enabledTools.add(bridge);
                }
            }
            for (String bridge : AgentResourceAllow.CLI_BUILTIN_BRIDGE_TOOLS) {
                if (!enabledTools.contains(bridge)) {
                    enabledTools.add(bridge);
                }
            }
        }
        template.setEnabledTools(enabledTools);
    }

    private static String userTextFrom(List<ChatMessage> msgs, MessageInfo lastUser) {
        if (lastUser == null || msgs == null) {
            return "";
        }
        for (ChatMessage msg : msgs) {
            if (msg.getInfo() == null || !lastUser.getId().equals(msg.getInfo().getId())) {
                continue;
            }
            String text = textFromMessage(msg);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private static String lastUserTextInSession(String sessionId) {
        if (MessageService.INSTANCE == null || sessionId == null) {
            return "";
        }
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg == null || hasToolPart(msg)) {
                continue;
            }
            if (msg.getInfo() != null && msg.getInfo().getMessageType() == ChatMsgType.USER) {
                String text = textFromMessage(msg);
                if (!text.isBlank()) {
                    return text;
                }
            }
        }
        for (ChatMessage msg : msgs) {
            if (msg == null || hasToolPart(msg)) {
                continue;
            }
            String text = textFromMessage(msg);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private static boolean hasToolPart(ChatMessage msg) {
        if (msg.getParts() == null) {
            return false;
        }
        for (MessagePart part : msg.getParts()) {
            if (part != null && part.getType() == MsgPartType.TOOL) {
                return true;
            }
        }
        return false;
    }

    private static String textFromMessage(ChatMessage msg) {
        if (msg.getParts() == null) {
            return "";
        }
        for (MessagePart part : msg.getParts()) {
            if (part == null) {
                continue;
            }
            if (part.getType() == MsgPartType.TEXT && part.getText() != null && !part.getText().isBlank()) {
                return part.getText();
            }
        }
        return "";
    }

    private static String loadMemoryPreload(String sessionId) {
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
        String userQuery = "";
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg == null || msg.getInfo() == null) continue;
            if (msg.getInfo().getMessageType() != ChatMsgType.USER) continue;
            userQuery = textFromMessage(msg);
            if (!userQuery.isBlank()) break;
        }
        if (userQuery.isEmpty()) return "";
        String userId = RequestCtx.currentUserId();
        if (userId == null) userId = "usr_default";
        return MemoryService.INSTANCE.loadPreload(sessionId, userQuery, userId);
    }
}