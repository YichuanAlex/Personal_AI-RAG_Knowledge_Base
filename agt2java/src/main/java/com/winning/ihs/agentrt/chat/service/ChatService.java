package com.winning.ihs.agentrt.chat.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.avatar.AvatarHelper;
import com.winning.ihs.agentrt.core.avatar.AvatarSessionBinder;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeBinder;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.chat.loop.MainLoopRunner;
import com.winning.ihs.agentrt.chat.loop.PromptStateEntry;
import com.winning.ihs.agentrt.chat.orchest.NlIntentDetector;
import com.winning.ihs.agentrt.chat.tools.ToolRegistry;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import org.springframework.stereotype.Component;
import org.springframework.ai.tool.ToolCallback;

import java.util.*;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * 对话运行时服务 — ChatService 对外门面。
 *
 * 职责：
 * - @PostConstruct: 通过 ToolRegistry 注册内置工具回调
 * - prompt(): 创建用户消息 → 进入 MainLoopRunner.mainLoop()
 * - 消息存储访问和 SSE 事件辅助方法
 *
 * 主循环逻辑已分离到 MainLoopRunner，工具注册已分离到 ToolRegistry。
 */
@Component
public class ChatService {

    private final ToolRegistry toolRegistry = new ToolRegistry(); // 工具注册中心
    private final MainLoopRunner mainLoopRunner = new MainLoopRunner(); // 主循环运行器

    public static volatile ChatService INSTANCE; // 单例实例
    private static final Logger log = LoggerFactory.getLogger(ChatService.class); // 日志器

    @jakarta.annotation.PostConstruct
    public void initToolCallbacks() { // @PostConstruct 初始化 — 注册所有内置工具回调
        INSTANCE = this;
        toolRegistry.initToolCallbacks();
        com.winning.ihs.agentrt.chat.plugin.TurnExtensionBootstrap.init();
    }

    /** 获取内置工具回调列表 */
    public List<ToolCallback> getBuiltinToolCallbacks() {
        return toolRegistry.getBuiltinToolCallbacks();
    }

    /** 获取 prompt 状态（暴露给外部监控） */
    public Map<String, PromptStateEntry> getPromptStates() {
        return mainLoopRunner.getPromptStates();
    }

    /** 列出会话消息 */
    public List<ChatMessage> getMessages(String sessionId) {
        return MessageService.INSTANCE.getMessages(sessionId);
    }

    public static Logger getLog() { return log; }

    // ===== 公开入口 =====

    /** 4 参数重载（无 extra system prompt） */
    public ChatMessage prompt(String sessionId, String userContent,
                              String agentName, String modelId) {
        return prompt(sessionId, userContent, agentName, modelId, null);
    }

    /** 创建用户消息并进入 MainLoop — 对应 TS PromptEntry.prompt */
    public ChatMessage prompt(String sessionId, String userContent,
                              String agentName, String modelId, String extraSystemPrompt) {
        log.info("=== PromptEntry for session {} === agent={}, model={}", sessionId, agentName, modelId);
        return promptInternal(sessionId, userContent, agentName, modelId, extraSystemPrompt, false);
    }

    /**
     * 创建"隐藏用户文本"的合成用户消息并进入 MainLoop。
     * 用于「全部执行」等后台触发场景：模型可见输入文本，但会话区不显示用户文本气泡。
     */
    public ChatMessage promptSyntheticUser(String sessionId, String userContent,
                                           String agentName, String modelId, String extraSystemPrompt) {
        log.info("=== PromptEntry(synthetic-user) for session {} === agent={}, model={}", sessionId, agentName, modelId);
        return promptInternal(sessionId, userContent, agentName, modelId, extraSystemPrompt, true);
    }

    /** ResumeWorker 重入入口 */
    public ChatMessage mainLoopPublic(String sessionId) {
        return mainLoopRunner.mainLoopPublic(sessionId);
    }

    /** PromptEntry 已创建用户消息后直接进入主循环 — 不重复创建消息 */
    public ChatMessage promptWithExistingMessage(String sessionId, String extraSystemPrompt) {
        return mainLoopRunner.mainLoop(sessionId, extraSystemPrompt);
    }

    /** 中止会话推理 */
    public void requestAbort(String sessionId) {
        mainLoopRunner.requestAbort(sessionId);
    }

    // ===== SSE 事件辅助方法 =====

    /** 发送 message.updated SSE 事件 */
    private void emitMessageUpdatedEvent(MessageInfo info) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("info", info);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", "message.updated");
        data.put("properties", properties);
        GlobalBus.INSTANCE.broadcast("message.updated", data);
    }

    /** 发送 message.part.updated SSE 事件 */
    private void emitPartUpdatedEvent(MessagePart part, String delta) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("part", part);
        if (delta != null) {
            properties.put("delta", delta);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", "message.part.updated");
        data.put("properties", properties);
        GlobalBus.INSTANCE.broadcast("message.part.updated", data);
    }

    private ChatMessage promptInternal(String sessionId, String userContent,
                                       String agentName, String modelId, String extraSystemPrompt,
                                       boolean syntheticUserText) {
        String effectiveAgent = resolveEffectiveAgent(sessionId, agentName);
        String effectiveModelId = modelId != null ? modelId : ChatModelFactory.INSTANCE.getDefaultModelId();

        // 自然语言意图检测：写入 pendingIntent，todo_add 完成后由后端决定是否自动启动编排器
        if (!syntheticUserText && userContent != null && !userContent.isBlank()) {
            ExecutionIntent.Info nlIntent = NlIntentDetector.detect(userContent, effectiveAgent, sessionId);
            if (nlIntent != null) {
                ExecutionIntent.put(nlIntent);
            }
        }

        AgentInfo resolvedAgent = AgentService.INSTANCE.getAgent(effectiveAgent);
        String workspaceScope = MemoryWorkspaceScope.resolveFromAgent(resolvedAgent);
        RequestCtx.setWorkspaceScope(workspaceScope);
        RequestCtx.captureSessionDirectory();
        DgSpaceRuntimeBinder.bindForAgent(resolvedAgent);
        log.debug("Prompt workspace scope for session {}: {}", sessionId, workspaceScope);
        if (resolvedAgent != null && AvatarHelper.isAvatar(resolvedAgent)) {
            AvatarSessionBinder.bindIfNeeded(sessionId, effectiveAgent);
        } else {
            AvatarSessionBinder.unbindIfNeeded(sessionId, effectiveAgent);
        }

        GlobalBus.INSTANCE.broadcast("prompt.start", Map.of(
                "type", "prompt.start", "properties", Map.of(
                        "sessionID", sessionId, "agent", effectiveAgent, "model", effectiveModelId)));

        MainLoopRunner.clearAbortRequest(sessionId);

        ChatMessage userMsg = MessageCreate.createUserMessage(sessionId, userContent);
        userMsg.getInfo().setAgent(effectiveAgent);
        userMsg.getInfo().setModel(effectiveModelId);
        userMsg.getInfo().setDirectory(Instance.directory());
        if (syntheticUserText && userMsg.getParts() != null) {
            for (MessagePart part : userMsg.getParts()) {
                if (part != null) {
                    part.setSynthetic(true);
                }
            }
        }

        if (syntheticUserText) {
            // synthetic-user 消息延迟加入 MessageService：在 mutex 获取后才加入，
            // 避免正在运行的主循环在下一轮迭代中提前看到此消息并为其创建 assistant 消息，
            // 导致后续排队的主循环误判为"已完成回复"而立刻退出。
            return mainLoopRunner.mainLoop(sessionId, extraSystemPrompt, userMsg);
        } else {
            MessageService.INSTANCE.getOrCreateSessionMessages(sessionId);
            MessageService.INSTANCE.addMessage(sessionId, userMsg);

            emitMessageUpdatedEvent(userMsg.getInfo());
            for (MessagePart part : userMsg.getParts()) {
                emitPartUpdatedEvent(part, null);
            }

            return mainLoopRunner.mainLoop(sessionId, extraSystemPrompt);
        }
    }

    private static String resolveEffectiveAgent(String sessionId, String agentName) {
        if (agentName != null && !agentName.isBlank()) {
            return agentName;
        }
        String bound = AvatarSessionBinder.getBoundAvatar(sessionId);
        if (bound != null && !bound.isBlank()) {
            return bound;
        }
        return AgentRTProp.INSTANCE.getDefaultAgent();
    }
}