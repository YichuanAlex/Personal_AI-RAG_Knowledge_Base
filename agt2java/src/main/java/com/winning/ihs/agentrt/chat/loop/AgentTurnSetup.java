package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.avatar.AvatarHelper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.chat.core.PromptTemplate;
import com.winning.ihs.agentrt.chat.core.ToolResolver;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.chat.input.RunMainTurnInput;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartBuilder;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import org.springframework.ai.tool.ToolCallback;

import java.util.*;

/**
 * 智能体轮次准备 — 解析 agent、构建 PromptTemplate、配置工具白名单、注入切换提醒。
 */
public class AgentTurnSetup {
    private static final Logger log = LoggerFactory.getLogger(AgentTurnSetup.class);

    /** 智能体解析结果 */
    public record AgentSetupResult(AgentInfo agent, PromptTemplate template,
                                   List<ToolCallback> toolCallbacks) {}

    /** 解析 agent + 构建 template + 解析工具，返回完整准备结果 */
    public static AgentSetupResult resolve(String agentName, String sessionId, String modelId, String providerId) {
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
        List<ToolCallback> toolCallbacks = ToolResolver.resolveToolCallbacks(
                agent, template, PromptService.INSTANCE.getBuiltinToolCallbacks());
        return new AgentSetupResult(agent, template, toolCallbacks);
    }

    /** 构建 PromptTemplate — 仅承载 agent 名、mode、工具白名单；身份 prompt 走 AgentInfo.getPrompt()。 */
    static PromptTemplate getPromptTemplate(String agentName, AgentInfo agentInfo, String sessionId) {
        if (agentInfo == null) {
            agentInfo = AgentService.INSTANCE.getAgent(agentName);
        }
        if (agentInfo == null) {
            return PromptTemplate.defaultAsk();
        }
        PromptTemplate template = new PromptTemplate();
        template.setAgentName(agentInfo.getName() != null ? agentInfo.getName() : agentName);
        String mode = agentInfo.getMode();
        template.setMode(mode != null && !mode.isBlank() ? mode : "primary");
        applyAgentToolAllowList(template, agentInfo, sessionId);
        return template;
    }

    /** 智能体工具白名单同步到 PromptTemplate.enabledTools */
    static void applyAgentToolAllowList(PromptTemplate template, AgentInfo agentInfo, String sessionId) {
        if (template == null || agentInfo == null || agentInfo.getTools() == null) {
            return;
        }
        List<String> allow = agentInfo.getTools().getAllow();
        if (allow == null || allow.isEmpty() || allow.contains("*")) {
            return;
        }
        List<String> enabledTools = new ArrayList<>(allow);
        if ("plan".equalsIgnoreCase(agentInfo.getName())) {
            String originAgent = PlanTransitionStore.peekOriginAgent(sessionId);
            boolean enteredViaPlanEnter = originAgent != null && !originAgent.isBlank();
            if (!enteredViaPlanEnter) {
                enabledTools.removeIf(t -> "plan_exit".equalsIgnoreCase(t));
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

    /** 智能体切换时，向用户消息尾部注入 agent-switch 提醒 */
    public static void insertAgentSwitchReminder(RunMainTurnInput input, String agentName,
                                                  AgentInfo agent, List<ChatMessage> msgs) {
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
        if (AgentRTProp.INSTANCE.isZh()) {
            reminder.append("活跃智能体已从 \"").append(lastFinished.getAgent())
                    .append("\" 切换为 \"").append(agentName).append("\"。\n");
            reminder.append("你现在必须以新智能体身份执行：遵循本智能体的系统说明与人格，不要延续上一智能体的口吻或行为。\n");
            if (!AvatarHelper.isAvatar(agent)) {
                reminder.append("当前为常规定制智能体（非数字分身），请使用自身配置的 prompt 与身份。\n");
            }
        } else {
            reminder.append("The active agent has changed from \"").append(lastFinished.getAgent())
                    .append("\" to \"").append(agentName).append("\".\n");
            reminder.append("You are now acting as the new agent. Follow YOUR system instructions and personality — do NOT continue the previous agent's persona, tone, or behavior.\n");
            if (!AvatarHelper.isAvatar(agent)) {
                reminder.append("You are a regular agent without avatar personality customization. Use your own configured prompt and identity.\n");
            }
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
}