package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.chat.tools.ToolResolver;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.chat.input.RunMainTurnInput;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartBuilder;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import org.springframework.ai.tool.ToolCallback;

import java.util.*;

/**
 * 智能体轮次准备 — 解析 agent、构建 ChatTemplate、配置工具白名单、注入切换提醒。
 */
public class AgentTurnSetup {
    private static final Logger log = LoggerFactory.getLogger(AgentTurnSetup.class);

    /** 智能体解析结果 */
    public record AgentSetupResult(AgentInfo agent, ChatTemplate template,
                                   List<ToolCallback> toolCallbacks) {}

    /** 解析 agent + 构建 template + 解析工具，返回完整准备结果 */
    public static AgentSetupResult resolve(String agentName, String sessionId, String modelId, String providerId) {
        Agent requested = EffectiveAgentResolver.resolveRuntime(agentName);
        AgentInfo agent = EffectiveAgentResolver.resolveEffectiveAgent(sessionId, agentName,
                requested != null ? requested.info() : null);
        if (agent == null) {
            Agent defaultAgent = AgentService.INSTANCE.getDefaultAgent();
            agent = defaultAgent != null ? defaultAgent.info() : null;
        }
        log.info("loop-turn-agent-resolution requestedAgent={} resolved={} isDefault={} promptLength={} hasAvatar={} userId={}",
                agentName,
                agent != null ? agent.getName() : "null",
                agent != null && !agent.getName().equals(agentName),
                agent != null && agent.getPrompt() != null ? agent.getPrompt().length() : 0,
                AvatarInfo.isAvatar(agent),
                RequestCtx.currentUserId());

        ChatTemplate template = getChatTemplate(agentName, agent, sessionId);
        List<ToolCallback> toolCallbacks = ToolResolver.resolveToolCallbacks(
                agent, template, ChatService.INSTANCE.getBuiltinToolCallbacks());
        return new AgentSetupResult(agent, template, toolCallbacks);
    }

    /** 构建 ChatTemplate — 仅承载 agent 名、mode、工具白名单；身份 prompt 走 AgentInfo.getPrompt()。 */
    static ChatTemplate getChatTemplate(String agentName, AgentInfo agentInfo, String sessionId) {
        if (agentInfo == null) {
            Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
            agentInfo = runtime != null ? runtime.info() : null;
        }
        if (agentInfo == null) {
            return ChatTemplate.defaultAsk();
        }
        ChatTemplate template = new ChatTemplate();
        template.setAgentName(agentName);
        String mode = agentInfo.getMode();
        template.setMode(mode != null && !mode.isBlank() ? mode : "primary");
        applyAgentToolAllowList(template, agentInfo, sessionId);
        return template;
    }

    /** 智能体工具白名单同步到 ChatTemplate.enabledTools */
    static void applyAgentToolAllowList(ChatTemplate template, AgentInfo agentInfo, String sessionId) {
        if (template == null || agentInfo == null || agentInfo.getTools() == null) {
            return;
        }
        List<String> allow = agentInfo.getTools().getAllow();
        if (allow == null || allow.isEmpty() || allow.contains("*")) {
            return;
        }
        List<String> enabledTools = new ArrayList<>(allow);
        if ("plan".equalsIgnoreCase(agentInfo.getName())) {
            enabledTools.removeIf(t -> "ask_question".equalsIgnoreCase(t));
            enabledTools.removeIf(t -> "question".equalsIgnoreCase(t));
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
            if (!AvatarInfo.isAvatar(agent)) {
                reminder.append("当前为常规定制智能体（非数字分身），请使用自身配置的 prompt 与身份。\n");
            }
        } else {
            reminder.append("The active agent has changed from \"").append(lastFinished.getAgent())
                    .append("\" to \"").append(agentName).append("\".\n");
            reminder.append("You are now acting as the new agent. Follow YOUR system instructions and personality — do NOT continue the previous agent's persona, tone, or behavior.\n");
            if (!AvatarInfo.isAvatar(agent)) {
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