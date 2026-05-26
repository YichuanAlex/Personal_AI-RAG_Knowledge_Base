package com.winning.ihs.agentrt.chat.dispatch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.loop.AgentResolver;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.chat.resolve.CreateUserMessage;
import com.winning.ihs.agentrt.chat.input.CreateUserMessageInput;
import com.winning.ihs.agentrt.chat.input.PromptEntryInput;
import com.winning.ihs.agentrt.chat.input.ShellInput;
import com.winning.ihs.agentrt.chat.state.SseEventEmitter;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.List;
import java.util.Map;;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * Prompt 入口点 — 对应 TS PromptEntry.ts 1:1。
 *
 * SSE 事件发送使用 SseEventEmitter。
 */
public class PromptEntry {

    private static final Logger log = LoggerFactory.getLogger(PromptEntry.class);

    /**
     * Prompt 入口 — 对应 TS PromptEntry.prompt(input)。
     */
    public static ChatMessage prompt(PromptEntryInput input) {
        // Shell 优先分支：如果有 shellCommand，委托给 PromptShell
        if (input.shellCommand != null && !input.shellCommand.isEmpty()) {
            log.info("=== Shell entry for session {} === command={}", input.sessionID, input.shellCommand);
            ShellInput shellInput = new ShellInput(input.sessionID);
            shellInput.command = input.shellCommand;
            shellInput.agent = input.agentName != null ? input.agentName : AgentRTProp.INSTANCE.getDefaultAgent();
            return PromptShell.promptShell(shellInput).toMessage();
        }

        // 正常 Prompt 分支：解析 agent、model，创建消息并进入 MainLoop
        log.info("=== PromptEntry for session {} === agent={}, model={}", input.sessionID, input.agentName, input.modelID);

        // 解析有效的 agent、model、provider
        String effectiveAgent = input.agentName != null ? input.agentName : AgentRTProp.INSTANCE.getDefaultAgent();
        String effectiveModelId = input.modelID != null ? input.modelID : ChatModelFactory.INSTANCE.getDefaultModelId();
        String effectiveProviderId = input.providerID != null ? input.providerID : AgentResolver.resolveProviderId(effectiveModelId);

        GlobalBus.INSTANCE.broadcast("prompt.start", Map.of(
                "sessionID", input.sessionID,
                "agent", effectiveAgent,
                "model", effectiveModelId
        ));

        CreateUserMessageInput createInput = new CreateUserMessageInput(input.sessionID);
        createInput.content = input.userContent;
        createInput.agentName = effectiveAgent;
        createInput.modelID = effectiveModelId;
        createInput.providerID = effectiveProviderId;
        ChatMessage userMsg = CreateUserMessage.createUserMessage(createInput);

        MessageService.INSTANCE.getOrCreateSessionMessages(input.sessionID);
        MessageService.INSTANCE.addMessage(input.sessionID, userMsg);

        // 使用 SseEventEmitter 发送 SSE 事件
        SseEventEmitter sse = new SseEventEmitter(input.sessionID, GlobalBus.INSTANCE);
        sse.emitMessageUpdated(userMsg.getInfo());
        for (MessagePart part : userMsg.getParts()) {
            sse.emitPartUpdated(part, null);
        }

        // noReply 模式：仅创建用户消息，不执行推理
        if (input.noReply) {
            log.info("noReply mode for session {}, returning user message directly", input.sessionID);
            return userMsg;
        }

        ChatMessage result = PromptService.INSTANCE.promptWithExistingMessage(input.sessionID, null);
        return result;
    }

    /** 便捷入口 */
    public static ChatMessage prompt(String sessionId, String userContent) {
        PromptEntryInput input = new PromptEntryInput(sessionId);
        input.userContent = userContent;
        return prompt(input);
    }

    /** 便捷入口 — 指定 agent 和 model */
    public static ChatMessage prompt(String sessionId, String userContent,
                                     String agentName, String modelId) {
        PromptEntryInput input = new PromptEntryInput(sessionId);
        input.userContent = userContent;
        input.agentName = agentName;
        input.modelID = modelId;
        return prompt(input);
    }
}