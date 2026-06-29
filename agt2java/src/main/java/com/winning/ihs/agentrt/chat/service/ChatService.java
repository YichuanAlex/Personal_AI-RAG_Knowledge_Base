package com.winning.ihs.agentrt.chat.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.tools.ToolRegistry;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.winning.ihs.agentrt.chat.group.GroupRouting;
import com.winning.ihs.agentrt.chat.loop.AbortReason;
import com.winning.ihs.agentrt.chat.loop.MainLoopRunner;
import com.winning.ihs.agentrt.chat.loop.PromptStateEntry;
import org.springframework.stereotype.Component;
import org.springframework.ai.tool.ToolCallback;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * 对话运行时服务 — ChatService 对外门面。
 *
 * <p>职责：
 * <ul>
 *   <li>工具回调注册、InteractService 初始化</li>
 *   <li>{@link #prompt} / {@link #promptSyntheticUser} 入口</li>
 *   <li>实际 prompt 管线见 {@link PromptInternalExecutor}</li>
 * </ul>
 */
@Component
public class ChatService {

    private final ToolRegistry toolRegistry = new ToolRegistry();
    private final MainLoopRunner mainLoopRunner = new MainLoopRunner();

    public static volatile ChatService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    @jakarta.annotation.PostConstruct
    public void initToolCallbacks() {
        INSTANCE = this;
        bootstrapInteractService();
        toolRegistry.initToolCallbacks();
        com.winning.ihs.agentrt.chat.plugin.TurnExtensionBootstrap.init();
    }

    private static void bootstrapInteractService() {
        if (InteractService.INSTANCE == null) {
            new InteractService();
        }
        if (InteractService.INSTANCE.getStore() == null) {
            InteractService.INSTANCE.init(AgentRTProp.INSTANCE);
        }
    }

    public List<ToolCallback> getBuiltinToolCallbacks() {
        return toolRegistry.getBuiltinToolCallbacks();
    }

    public Map<String, PromptStateEntry> getPromptStates() {
        return mainLoopRunner.getPromptStates();
    }

    public List<ChatMessage> getMessages(String sessionId) {
        return MessageService.INSTANCE.getMessages(sessionId);
    }

    public static Logger getLog() { return log; }

    // ===== 公开入口 =====

    public ChatMessage prompt(String sessionId, String userContent,
                              String agentName, String modelId) {
        return prompt(sessionId, userContent, agentName, modelId, null, null);
    }

    public ChatMessage prompt(String sessionId, String userContent,
                              String agentName, String modelId, String extraSystemPrompt) {
        return prompt(sessionId, userContent, agentName, modelId, extraSystemPrompt, null);
    }

    public ChatMessage prompt(String sessionId, String userContent,
                              String agentName, String modelId, String extraSystemPrompt,
                              GroupRouting groupRouting) {
        return prompt(sessionId, userContent, agentName, modelId, extraSystemPrompt, groupRouting, null);
    }

    public ChatMessage prompt(String sessionId, String userContent,
                              String agentName, String modelId, String extraSystemPrompt,
                              GroupRouting groupRouting,
                              List<Map<String, Object>> inlineFileParts) {
        log.info("=== PromptEntry for session {} === agent={}, model={}", sessionId, agentName, modelId);
        return promptInternal(sessionId, userContent, agentName, modelId, extraSystemPrompt,
                false, groupRouting, null, inlineFileParts);
    }

    /**
     * 创建 synthetic user 消息并进入 MainLoop。
     * 模型可见输入，UI 不展示用户气泡（群组叫席、待办触发等）。
     */
    public ChatMessage promptSyntheticUser(String sessionId, String userContent,
                                           String agentName, String modelId, String extraSystemPrompt) {
        return promptSyntheticUser(sessionId, userContent, agentName, modelId, extraSystemPrompt, null);
    }

    public ChatMessage promptSyntheticUser(String sessionId, String userContent,
                                           String agentName, String modelId, String extraSystemPrompt,
                                           Map<String, Object> syntheticPartMetadata) {
        log.info("=== PromptEntry(synthetic-user) for session {} === agent={}, model={}",
                sessionId, agentName, modelId);
        return promptInternal(sessionId, userContent, agentName, modelId, extraSystemPrompt,
                true, null, syntheticPartMetadata);
    }

    public ChatMessage mainLoopPublic(String sessionId) {
        return mainLoopRunner.mainLoopPublic(sessionId);
    }

    public ChatMessage promptWithExistingMessage(String sessionId, String extraSystemPrompt) {
        return mainLoopRunner.mainLoop(sessionId, extraSystemPrompt);
    }

    public void requestAbort(String sessionId) {
        requestAbort(sessionId, AbortReason.USER_ABORT);
    }

    public void requestAbort(String sessionId, AbortReason reason) {
        mainLoopRunner.requestAbort(sessionId, reason);
    }

    // ===== prompt 内部入口（委托 PromptInternalExecutor） =====

    private ChatMessage promptInternal(
            String sessionId,
            String userContent,
            String agentName,
            String modelId,
            String extraSystemPrompt,
            boolean syntheticUserText,
            GroupRouting groupRouting,
            Map<String, Object> syntheticPartMetadata) {
        return promptInternal(sessionId, userContent, agentName, modelId, extraSystemPrompt,
                syntheticUserText, groupRouting, syntheticPartMetadata, null);
    }

    private ChatMessage promptInternal(
            String sessionId,
            String userContent,
            String agentName,
            String modelId,
            String extraSystemPrompt,
            boolean syntheticUserText,
            GroupRouting groupRouting,
            Map<String, Object> syntheticPartMetadata,
            List<Map<String, Object>> inlineFileParts) {
        return PromptInternalExecutor.execute(
                mainLoopRunner,
                sessionId,
                userContent,
                agentName,
                modelId,
                extraSystemPrompt,
                syntheticUserText,
                groupRouting,
                syntheticPartMetadata,
                inlineFileParts,
                this::emitMessageUpdatedEvent,
                this::emitPartUpdatedEvent);
    }

    private void emitMessageUpdatedEvent(MessageInfo info) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("info", info);
        GlobalBus.INSTANCE.broadcast("message.updated", Map.of(
                "type", "message.updated", "properties", properties));
    }

    private void emitPartUpdatedEvent(MessagePart part, String delta) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("part", part);
        if (delta != null) {
            properties.put("delta", delta);
        }
        GlobalBus.INSTANCE.broadcast("message.part.updated", Map.of(
                "type", "message.part.updated", "properties", properties));
    }
}
