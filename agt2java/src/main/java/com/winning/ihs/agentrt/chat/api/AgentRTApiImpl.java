package com.winning.ihs.agentrt.chat.api;

import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import com.winning.ihs.agentrt.tools.a2ui.A2uiCatalogResolver;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.function.Consumer;

/**
 * 嵌入式 AgentRT API 实现类。
 *
 * <p>委托 {@link ChatService} 执行 prompt，委托 {@link InteractService} 处理交互回复/拒绝，
 * 通过 {@link GlobalBus} 和 {@link Bus} 注册监听器将状态变化映射到 {@link ChatStateCallback}。</p>
 *
 * <h3>监听器生命周期</h3>
 * <p>每次 promptAsync 在启动前注册一组监听器（按 sessionID 过滤），存入 activeListeners。
 * prompt.complete 或 prompt_error 触发后自动清理对应 sessionID 的全部监听器。</p>
 *
 * <h3>线程模型</h3>
 * <p>promptAsync 提交到 daemon 线程池，executor 线程设置 RequestCtx + InstanceContext。
 * GlobalBus 监听器在广播线程（MainLoopRunner 或 InteractService）上触发 callback。</p>
 */
@Component
public class AgentRTApiImpl implements AgentRTApi {

    private static final Logger log = LoggerFactory.getLogger(AgentRTApiImpl.class);

    /** 全局静态实例 — @PostConstruct 后可用 */
    public static volatile AgentRTApi INSTANCE;

    private final ExecutorService executor = Executors.newCachedThreadPool(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "agentrt-api-prompt");
            t.setDaemon(true);
            return t;
        }
    });

    /** 按 sessionID 管理活跃监听器集合 */
    private final ConcurrentHashMap<String, ListenerSet> activeListeners = new ConcurrentHashMap<>();

    @PostConstruct
    public void init() {
        INSTANCE = this;
        log.info("AgentRTApi initialized");
    }

    // ── promptAsync ──

    @Override
    public void promptAsync(String sessionID, String content, String agent, String modelId,
                            String extraSystemPrompt, String workspaceDir,
                            String userId, String providerId,
                            ChatStateCallback callback) {
        promptAsyncInternal(sessionID, content, agent, modelId,
                extraSystemPrompt, workspaceDir, userId, providerId,
                callback, false);
    }

    @Override
    public void promptAsync(String sessionID, String content, String agent, String modelId,
                            ChatStateCallback callback) {
        promptAsync(sessionID, content, agent, modelId,
                null, null, null, null, callback);
    }

    @Override
    public void promptAsyncSynthetic(String sessionID, String content, String agent, String modelId,
                                     String extraSystemPrompt, String workspaceDir,
                                     String userId, String providerId,
                                     ChatStateCallback callback) {
        promptAsyncInternal(sessionID, content, agent, modelId,
                extraSystemPrompt, workspaceDir, userId, providerId,
                callback, true);
    }

    private void promptAsyncInternal(String sessionID, String content, String agent, String modelId,
                                     String extraSystemPrompt, String workspaceDir,
                                     String userId, String providerId,
                                     ChatStateCallback callback, boolean synthetic) {
        // 1. 注册监听器（在 prompt 启动前，确保不遗漏事件）
        ListenerSet listeners = registerListeners(sessionID, callback);
        activeListeners.put(sessionID, listeners);

        // 2. 解析工作目录
        String finalWorkspaceDir = resolveWorkspaceDir(workspaceDir, sessionID);

        // 3. 提交到 executor 线程，设置 RequestCtx + InstanceContext
        executor.submit(() -> runWithRequestContext(sessionID, userId, providerId, () ->
                InstanceContext.run(finalWorkspaceDir, () -> {
                    try {
                        if (synthetic) {
                            ChatService.INSTANCE.promptSyntheticUser(
                                    sessionID, content, agent, modelId, extraSystemPrompt);
                        } else {
                            ChatService.INSTANCE.prompt(
                                    sessionID, content, agent, modelId, extraSystemPrompt);
                        }
                        // prompt.complete / prompt_error 由 MainLoopRunner.releaseMutex 广播，
                        // 监听器会自动触发 onPromptStop + cleanupListeners。
                    } catch (Exception e) {
                        // 异步 fallback：MainLoopRunner 未捕获的错误
                        String stackTrace = e.toString();
                        if (e.getCause() != null) {
                            stackTrace += " | Cause: " + e.getCause().toString();
                        }
                        GlobalBus.INSTANCE.broadcast("prompt_error", Map.of(
                                "type", "prompt_error",
                                "properties", Map.of(
                                        "sessionID", sessionID,
                                        "error", e.getMessage(),
                                        "stackTrace", stackTrace)));
                        log.error("AgentRTApi prompt error (outside MainLoopRunner): {}", stackTrace);
                        SessionStateTracker.INSTANCE.finish(sessionID);
                        // cleanupListeners 由 prompt_error 监听器自动触发
                    }
                })
        ));
    }

    // ── 交互回复/拒绝 ──

    @Override
    public boolean replyInteract(String requestID, Map<String, Object> replyData) {
        return InteractService.INSTANCE.reply(requestID, replyData);
    }

    @Override
    public boolean rejectInteract(String requestID) {
        return InteractService.INSTANCE.reject(requestID);
    }

    // ── 中止 ──

    @Override
    public void abort(String sessionID) {
        ChatService.INSTANCE.requestAbort(sessionID);
    }

    // ── 监听器注册 ──

    /**
     * 注册一组 GlobalBus + Bus 监听器，按 sessionID 过滤，映射到 ChatStateCallback。
     */
    private ListenerSet registerListeners(String sessionID, ChatStateCallback callback) {
        ListenerSet set = new ListenerSet();

        // ── prompt.start → onPromptStart ──
        set.promptStartListener = payload -> {
            Bus.EventPayload inner = payload.getPayload();
            if (inner == null || inner.getProperties() == null) return;
            Map<String, Object> props = toMap(inner.getProperties());
            if (!sessionID.equals(props.get("sessionID"))) return;
            callback.onPromptStart(sessionID,
                    (String) props.getOrDefault("agent", ""),
                    (String) props.getOrDefault("model", ""));
        };
        GlobalBus.on("prompt.start", set.promptStartListener);

        // ── prompt.complete → onPromptStop (成功) + cleanup ──
        set.promptCompleteListener = payload -> {
            Bus.EventPayload inner = payload.getPayload();
            if (inner == null || inner.getProperties() == null) return;
            Map<String, Object> props = toMap(inner.getProperties());
            if (!sessionID.equals(props.get("sessionID"))) return;
            try {
                callback.onPromptStop(sessionID, null, null);
            } finally {
                cleanupListeners(sessionID);
            }
        };
        GlobalBus.on("prompt.complete", set.promptCompleteListener);

        // ── prompt_error → onPromptStop (出错) + cleanup ──
        Consumer<Bus.GlobalBusEventPayload> errorHandler = payload -> {
            Bus.EventPayload inner = payload.getPayload();
            if (inner == null || inner.getProperties() == null) return;
            Map<String, Object> props = toMap(inner.getProperties());
            if (!sessionID.equals(props.get("sessionID"))) return;
            try {
                callback.onPromptStop(sessionID,
                        (String) props.getOrDefault("error", "unknown"),
                        (String) props.getOrDefault("stackTrace", ""));
            } finally {
                cleanupListeners(sessionID);
            }
        };
        // MainLoopRunner / ChatController 广播 "prompt_error"
        GlobalBus.on("prompt_error", errorHandler);
        // RetryHandler 通过 ctx.emit 广播 "prompt.error"（经 SseEventEmitter → GlobalBus.broadcast）
        // broadcast 现已同时通知进程内静态监听器
        GlobalBus.on("prompt.error", errorHandler);
        set.promptErrorListener = errorHandler;

        // ── interact.asked → onA2uiForm / onQuestionForm ──
        // 使用 Bus.subscribe（类型化路径）直接获取 InteractRequest 对象
        set.interactAskedUnsub = Bus.subscribe(InteractService.Asked, eventPayload -> {
            InteractRequest req = (InteractRequest) eventPayload.getProperties();
            if (req == null || !sessionID.equals(req.getSessionID())) return;
            if ("surface".equals(req.getType())) {
                boolean blocking = isBlockingSurface(req);
                callback.onA2uiForm(req, blocking);
            } else if ("question".equals(req.getType())) {
                callback.onQuestionForm(req);
            }
        });

        // ── session.status → onSessionStatus ──
        set.sessionStatusListener = payload -> {
            Bus.EventPayload inner = payload.getPayload();
            if (inner == null || inner.getProperties() == null) return;
            Map<String, Object> props = toMap(inner.getProperties());
            if (!sessionID.equals(props.get("sessionID"))) return;
            Object statusObj = props.get("status");
            if (statusObj instanceof Map<?, ?> status) {
                callback.onSessionStatus(sessionID, "busy".equals(status.get("type")));
            }
        };
        GlobalBus.on("session.status", set.sessionStatusListener);

        // ── message.updated / message.part.updated → onMessageUpdate ──
        Consumer<Bus.GlobalBusEventPayload> messageHandler = payload -> {
            Bus.EventPayload inner = payload.getPayload();
            if (inner == null || inner.getProperties() == null) return;
            Map<String, Object> props = toMap(inner.getProperties());
            // 从 info 或 part 中提取 sessionID
            String eventSid = extractSessionIdFromProps(props);
            if (eventSid == null || !sessionID.equals(eventSid)) return;
            String eventType = inner.getType();
            if (eventType != null) {
                callback.onMessageUpdate(sessionID, eventType, props);
            }
        };
        GlobalBus.on("message.updated", messageHandler);
        GlobalBus.on("message.part.updated", messageHandler);
        set.messageUpdatedListener = messageHandler;

        return set;
    }

    /**
     * 清理指定 sessionID 的所有监听器。
     */
    private void cleanupListeners(String sessionID) {
        ListenerSet set = activeListeners.remove(sessionID);
        if (set == null) {
            log.debug("No active listeners to cleanup for session {}", sessionID);
            return;
        }
        GlobalBus.off("prompt.start", set.promptStartListener);
        GlobalBus.off("prompt.complete", set.promptCompleteListener);
        GlobalBus.off("prompt_error", set.promptErrorListener);
        GlobalBus.off("prompt.error", set.promptErrorListener);
        GlobalBus.off("session.status", set.sessionStatusListener);
        GlobalBus.off("message.updated", set.messageUpdatedListener);
        GlobalBus.off("message.part.updated", set.messageUpdatedListener);
        if (set.interactAskedUnsub != null) {
            set.interactAskedUnsub.run();
        }
        log.debug("Cleaned up listeners for session {}", sessionID);
    }

    // ── Blocking 检测 ──

    /**
     * 判断 surface 交互是否为 blocking（await_surface）还是 non-blocking（display_surface）。
     * 通过 A2uiCatalogResolver.findTemplate 查询 formId 的 catalogMeta.mode。
     * findTemplate 是公开方法，返回 TemplateHit（包含 FormMeta.mode）。
     */
    private boolean isBlockingSurface(InteractRequest req) {
        Map<String, Object> payload = req.getPayload();
        String formId = payload != null ? (String) payload.get("formId") : null;
        if (formId != null && !formId.isBlank()) {
            A2uiCatalogResolver.TemplateHit hit = A2uiCatalogResolver.findTemplate(formId);
            if (hit != null && hit.meta != null && hit.meta.mode != null) {
                return "blocking".equals(hit.meta.mode);
            }
        }
        // 无 catalog 信息时默认 blocking（await_surface 是主要使用场景）
        return true;
    }

    // ── 工具方法 ──

    private static void runWithRequestContext(String sessionId, String userId, String providerId, Runnable action) {
        RequestCtx.setCurrent(sessionId, userId, providerId);
        try {
            action.run();
        } finally {
            RequestCtx.clear();
        }
    }

    private static String resolveWorkspaceDir(String queryDir, String sessionId) {
        if (queryDir != null && !queryDir.isBlank()) return queryDir.trim();
        String fromCtx = InstanceContext.get();
        if (fromCtx != null && !fromCtx.isBlank()) return fromCtx;
        Session session = SessionService.INSTANCE.getById(sessionId);
        if (session != null && session.getDirectory() != null && !session.getDirectory().isBlank()) {
            return session.getDirectory().trim();
        }
        return Instance.directory();
    }

    /**
     * 将 Bus.EventPayload 的 properties 转换为 Map。
     * properties 可能是 Map、InteractRequest 或其他对象。
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> toMap(Object properties) {
        if (properties instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }

    /**
     * 从 message 事件 properties 中提取 sessionID。
     * info 对象可能包含 sessionId，part 对象也可能包含 sessionID。
     */
    private static String extractSessionIdFromProps(Map<String, Object> props) {
        // 优先从 properties.sessionID 直接获取
        Object directSid = props.get("sessionID");
        if (directSid instanceof String sid && !sid.isBlank()) return sid;

        // 从 info 对象中获取
        Object infoObj = props.get("info");
        if (infoObj instanceof Map<?, ?> info) {
            Object sid = info.get("sessionID");
            if (sid instanceof String s && !s.isBlank()) return s;
            Object sessionId = info.get("sessionId");
            if (sessionId instanceof String s && !s.isBlank()) return s;
        }

        // 从 part 对象中获取
        Object partObj = props.get("part");
        if (partObj instanceof Map<?, ?> part) {
            Object sid = part.get("sessionID");
            if (sid instanceof String s && !s.isBlank()) return s;
            Object sessionId = part.get("sessionId");
            if (sessionId instanceof String s && !s.isBlank()) return s;
        }

        return null;
    }

    // ── 内部类：监听器引用集合 ──

    private static class ListenerSet {
        Consumer<Bus.GlobalBusEventPayload> promptStartListener;
        Consumer<Bus.GlobalBusEventPayload> promptCompleteListener;
        Consumer<Bus.GlobalBusEventPayload> promptErrorListener;     // 同一 handler 监听 prompt_error + prompt.error
        Runnable interactAskedUnsub;                                 // Bus.subscribe 返回的取消订阅函数
        Consumer<Bus.GlobalBusEventPayload> sessionStatusListener;
        Consumer<Bus.GlobalBusEventPayload> messageUpdatedListener;  // 同一 handler 监听 message.updated + message.part.updated
    }
}
