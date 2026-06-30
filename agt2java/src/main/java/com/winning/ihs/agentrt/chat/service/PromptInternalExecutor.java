package com.winning.ihs.agentrt.chat.service;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.asset.avatar.AvatarSessionBinder;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.base.agtdto.PromptGroup;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.store.SessionGroupData;
import com.winning.ihs.agentrt.chat.group.GroupRouting;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.chat.loop.MainLoopRunner;
import com.winning.ihs.agentrt.chat.orchest.NlIntentDetector;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * {@link ChatService} 内部 prompt 管线 — 把原 {@code promptInternal} 拆成可读的阶段。
 *
 * <pre>
 * 1. resolveAgentAndRuntime   — agent/model、工作区、MCP、分身绑定
 * 2. detectNlIntent           — 自然语言待办意图（仅真实用户消息）
 * 3. broadcastPromptStart     — SSE prompt.start
 * 4. GroupBoundPromptRouter   — 群组路由（可能短路 GroupOrch 或入队；mention jump 可 requestAbort）
 * 5. buildUserMessage         — 构造 user 消息（synthetic 标记 / routing metadata）
 * 6. enterMainLoop            — 持久化 + MainLoopRunner（持锁后清除 abort 标记）
 * </pre>
 */
public final class PromptInternalExecutor {

    private static final Logger log = LoggerFactory.getLogger(PromptInternalExecutor.class);

    private PromptInternalExecutor() {}

    /**
     * 在 prompt 管线开始前应用请求体中的 {@link PromptGroup}。
     *
     * <p>只处理会话级字段（{@code id}、{@code active}）；{@code group.routing} 由
     * {@link GroupBoundPromptRouter} 通过 {@link PromptRequestContext#explicitRouting} 消费。
     *
     * <ul>
     *   <li>{@code active=false} → {@link GroupSessionBinder#stopGroupConsultation}</li>
     *   <li>{@code active=true} + {@code id} → bind + 必要时 {@link GroupSessionState#start}</li>
     * </ul>
     */
    public static void applyGroupContext(String sessionId, PromptGroup group) {
        if (sessionId == null || sessionId.isBlank() || group == null) {
            return;
        }
        if (!group.isActive()) {
            GroupSessionBinder.stopGroupConsultation(sessionId);
            return;
        }
        String groupId = group.getId();
        if (groupId == null || groupId.isBlank()) {
            return;
        }
        GroupSessionState gss = GroupSessionState.forSession(sessionId);
        if (gss.isConsultationActive() && groupId.equals(gss.getGroupId())) {
            // 已在会商中：勿 bind（会把 session.data.group.active 写回 false）
            SessionGroupData.writeGroup(sessionId, groupId, true);
            return;
        }
        GroupSessionBinder.bind(sessionId, groupId);
        gss.start(groupId);
    }

    static ChatMessage execute(
            MainLoopRunner mainLoopRunner,
            String sessionId,
            String userContent,
            String agentName,
            String modelId,
            String extraSystemPrompt,
            boolean syntheticUserText,
            GroupRouting groupRouting,
            Map<String, Object> syntheticPartMetadata,
            List<Map<String, Object>> inlineFileParts,
            Consumer<MessageInfo> messageUpdatedEmitter,
            BiConsumer<MessagePart, String> partUpdatedEmitter) {

        PromptRequestContext ctx = new PromptRequestContext(
                sessionId, userContent, agentName, modelId, extraSystemPrompt,
                syntheticUserText, groupRouting, syntheticPartMetadata);

        resolveAgentAndRuntime(ctx);
        detectNlIntent(ctx);
        broadcastPromptStart(ctx);

        ChatMessage groupShortCircuit = GroupBoundPromptRouter.tryRoute(ctx, mainLoopRunner);
        if (groupShortCircuit != null) {
            return groupShortCircuit;
        }

        ChatMessage userMsg = buildUserMessage(ctx, inlineFileParts);
        return enterMainLoop(mainLoopRunner, ctx, userMsg, messageUpdatedEmitter, partUpdatedEmitter);
    }

    // ── 阶段 1：运行时准备 ──

    private static void resolveAgentAndRuntime(PromptRequestContext ctx) {
        ctx.effectiveAgent = resolveEffectiveAgent(ctx.sessionId, ctx.effectiveAgent);
        if (ctx.effectiveModelId == null || ctx.effectiveModelId.isBlank()) {
            ctx.effectiveModelId = ChatModelFactory.INSTANCE.getDefaultModelId();
        }

        Agent requested = EffectiveAgentResolver.resolveRuntime(ctx.effectiveAgent);
        ctx.resolvedAgent = EffectiveAgentResolver.resolveEffectiveAgent(
                ctx.sessionId, ctx.effectiveAgent, requested != null ? requested.info() : null);
        if (ctx.resolvedAgent == null) {
            Agent defaultAgent = AgentService.INSTANCE.getDefaultAgent();
            ctx.resolvedAgent = defaultAgent != null ? defaultAgent.info() : null;
        }

        String workspaceScope = MemoryWorkspaceScope.resolveFromAgent(ctx.resolvedAgent);
        RequestCtx.setWorkspaceScope(workspaceScope);
        RequestCtx.captureSessionDirectory();
        if (GroupSessionBinder.isGroupConsultationActive(ctx.sessionId)) {
            GroupSessionState.forSession(ctx.sessionId);
        }
        DgspaceService.bindForAgent(ctx.resolvedAgent);
        RuntimeAssetsLoader.ensureScopeMcpsConnected();
        log.debug("Prompt workspace scope for session {}: {}", ctx.sessionId, workspaceScope);

        bindAvatarIfNeeded(ctx);
    }

    private static void bindAvatarIfNeeded(PromptRequestContext ctx) {
        if (ctx.resolvedAgent != null && AvatarInfo.isAvatar(ctx.resolvedAgent)) {
            AvatarSessionBinder.bindIfNeeded(ctx.sessionId, ctx.effectiveAgent);
        } else {
            AvatarSessionBinder.unbindIfNeeded(ctx.sessionId, ctx.effectiveAgent);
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

    // ── 阶段 2：NL 意图（待办编排触发用） ──

    private static void detectNlIntent(PromptRequestContext ctx) {
        if (!ctx.hasVisibleUserText()) {
            return;
        }
        ExecutionIntent.Info nlIntent = NlIntentDetector.detect(
                ctx.userContent, ctx.effectiveAgent, ctx.sessionId);
        if (nlIntent != null) {
            ExecutionIntent.put(nlIntent);
        }
    }

    // ── 阶段 3：前端 busy 指示 ──

    private static void broadcastPromptStart(PromptRequestContext ctx) {
        GlobalBus.INSTANCE.broadcast("prompt.start", Map.of(
                "type", "prompt.start",
                "properties", Map.of(
                        "sessionID", ctx.sessionId,
                        "agent", ctx.effectiveAgent,
                        "model", ctx.effectiveModelId)));
    }

    // ── 阶段 5：构造 user 消息 ──

    private static ChatMessage buildUserMessage(PromptRequestContext ctx,
                                                List<Map<String, Object>> inlineFileParts) {
        ChatMessage userMsg = MessageCreate.createUserMessage(ctx.sessionId, ctx.userContent);
        userMsg.getInfo().setAgent(ctx.effectiveAgent);
        userMsg.getInfo().setModel(ctx.effectiveModelId);
        userMsg.getInfo().setDirectory(Instance.directory());
        attachGroupRoutingMetadata(userMsg, ctx.explicitRouting);

        // 工作区行内文件引用（@绝对路径 chip）持久化为 file part，渲染端据此整体高亮
        if (inlineFileParts != null && !inlineFileParts.isEmpty()) {
            List<MessagePart> parts = new ArrayList<>(userMsg.getParts());
            String msgId = userMsg.getInfo().getId();
            for (Map<String, Object> fp : inlineFileParts) {
                parts.add(toFilePart(fp, ctx.sessionId, msgId));
            }
            userMsg.setParts(parts);
        }

        if (ctx.syntheticUserText && userMsg.getParts() != null) {
            for (MessagePart part : userMsg.getParts()) {
                if (part == null) {
                    continue;
                }
                part.setSynthetic(true);
                if (ctx.syntheticPartMetadata != null && !ctx.syntheticPartMetadata.isEmpty()) {
                    part.setMetadata(new LinkedHashMap<>(ctx.syntheticPartMetadata));
                }
            }
        }
        return userMsg;
    }

    /** 前端 file part map → MessagePart（FILE 类型，带 source.text 区间）。 */
    @SuppressWarnings("unchecked")
    private static MessagePart toFilePart(Map<String, Object> fp, String sessionId, String msgId) {
        String mime = fp.get("mime") instanceof String ? (String) fp.get("mime") : "text/plain";
        String filename = fp.get("filename") instanceof String ? (String) fp.get("filename") : null;
        String url = fp.get("url") instanceof String ? (String) fp.get("url") : null;
        Map<String, Object> source = null;
        Object src = fp.get("source");
        if (src instanceof Map) {
            source = new LinkedHashMap<>((Map<String, Object>) src);
        }
        return MessagePart.builder()
                .type(MsgPartType.FILE)
                .id("part_" + System.nanoTime())
                .sessionID(sessionId)
                .messageID(msgId)
                .mime(mime)
                .filename(filename)
                .url(url)
                .source(source)
                .build();
    }

    private static void attachGroupRoutingMetadata(ChatMessage userMsg, GroupRouting routing) {
        if (routing == null || !routing.isExplicit() || userMsg.getParts() == null) {
            return;
        }
        for (MessagePart part : userMsg.getParts()) {
            if (part != null && part.getType() == MsgPartType.TEXT) {
                part.setMetadata(routing.toUserPartMetadata());
                break;
            }
        }
    }

    // ── 阶段 6：进入 MainLoop ──

    private static ChatMessage enterMainLoop(
            MainLoopRunner mainLoopRunner,
            PromptRequestContext ctx,
            ChatMessage userMsg,
            Consumer<MessageInfo> messageUpdatedEmitter,
            BiConsumer<MessagePart, String> partUpdatedEmitter) {

        if (ctx.syntheticUserText) {
            // synthetic-user 延迟入队：在 mutex 获取后才写入 MessageService，
            // 避免并发 MainLoop 提前看到此消息并误判「已有 assistant 回复」而退出。
            return mainLoopRunner.mainLoop(ctx.sessionId, ctx.extraSystemPrompt, userMsg);
        }

        MessageService.INSTANCE.getOrCreateSessionMessages(ctx.sessionId);
        MessageService.INSTANCE.addMessage(ctx.sessionId, userMsg);
        messageUpdatedEmitter.accept(userMsg.getInfo());
        if (userMsg.getParts() != null) {
            for (MessagePart part : userMsg.getParts()) {
                partUpdatedEmitter.accept(part, null);
            }
        }
        return mainLoopRunner.mainLoop(ctx.sessionId, ctx.extraSystemPrompt);
    }
}
