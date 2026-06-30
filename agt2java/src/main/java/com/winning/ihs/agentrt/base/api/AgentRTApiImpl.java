package com.winning.ihs.agentrt.base.api;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.sess.state.SessionStatus;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.function.Consumer;

/**
 * 嵌入式 AgentRT API 实现类。
 *
 * <p>委托 {@link ChatService} 执行 prompt，通过永久 GlobalBus 监听器
 * 将会话状态变化异步映射到 {@link ChatStateCallback}。</p>
 *
 * <h3>回调路由</h3>
 * <p>查找优先级：{@code sessionCallbacks.get(sid)} > {@code defaultCallback}。</p>
 * <p>per-call callback 在 onIdle/onError 触发后自动从 sessionCallbacks 移除。</p>
 *
 * <h3>线程模型</h3>
 * <p>永久监听器在 GlobalBus 广播线程上仅做轻量提取（< 1ms），
 * 回调提交到独立 {@code agentrt-callback} 线程异步执行，不阻塞主流程。</p>
 */
@Component
public class AgentRTApiImpl implements AgentRTApi {

    private static final Logger log = LoggerFactory.getLogger(AgentRTApiImpl.class);

    /** 全局静态实例 — @PostConstruct 后可用 */
    public static volatile AgentRTApi INSTANCE;

    // ── 回调路由 ──

    /** 全局默认回调 — registerCallback 设置 */
    private volatile ChatStateCallback defaultCallback;

    /** per-call 回调覆盖 — 按 sessionID 存储，onIdle/onError 后自动移除 */
    private final ConcurrentHashMap<String, ChatStateCallback> sessionCallbacks = new ConcurrentHashMap<>();

    // ── 线程池 ──

    /** prompt 提交线程池 */
    private final ExecutorService executor = Executors.newCachedThreadPool(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "agentrt-api-prompt");
            t.setDaemon(true);
            return t;
        }
    });

    /** 回调分发线程池 — 异步执行，不阻塞主流程 */
    private final ExecutorService callbackExecutor = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "agentrt-callback");
            t.setDaemon(true);
            return t;
        }
    });

    // ── 初始化 ──

    @PostConstruct
    public void init() {
        INSTANCE = this;
        initPermanentListeners();
        log.info("AgentRTApi initialized with permanent listeners");
    }

    /**
     * 注册永久 GlobalBus 监听器 — 异步分发回调。
     * 监听器仅做轻量提取，回调提交到 callbackExecutor，不阻塞广播线程。
     */
    private void initPermanentListeners() {
        // ── session.status → onBusy / onIdle ──
        GlobalBus.on("session.status", payload -> {
            Bus.EventPayload inner = payload.getPayload();
            if (inner == null || inner.getProperties() == null) return;
            Map<String, Object> props = toMap(inner.getProperties());
            String sid = (String) props.get("sessionID");
            if (sid == null) return;
            ChatStateCallback cb = findCallback(sid);
            if (cb == null) return;

            Object statusObj = props.get("status");
            boolean busy = false;
            if (statusObj instanceof Map<?, ?> status) {
                busy = "busy".equals(status.get("type"));
            }

            if (busy) {
                callbackExecutor.execute(() -> {
                    try { cb.onBusy(sid); }
                    catch (Exception e) { log.warn("Callback onBusy error for {}: {}", sid, e.getMessage()); }
                });
            } else {
                callbackExecutor.execute(() -> {
                    try { cb.onIdle(sid); }
                    catch (Exception e) { log.warn("Callback onIdle error for {}: {}", sid, e.getMessage()); }
                    finally { sessionCallbacks.remove(sid); }
                });
            }
        });

        // ── prompt_error → onError ──
        Consumer<Bus.GlobalBusEventPayload> errorHandler = payload -> {
            Bus.EventPayload inner = payload.getPayload();
            if (inner == null || inner.getProperties() == null) return;
            Map<String, Object> props = toMap(inner.getProperties());
            String sid = (String) props.getOrDefault("sessionID", "");
            if (sid.isEmpty()) return;
            ChatStateCallback cb = findCallback(sid);
            if (cb == null) return;

            String error = (String) props.getOrDefault("error", "unknown");
            callbackExecutor.execute(() -> {
                try { cb.onError(sid, error); }
                catch (Exception e) { log.warn("Callback onError error for {}: {}", sid, e.getMessage()); }
                finally { sessionCallbacks.remove(sid); }
            });
        };
        GlobalBus.on("prompt_error", errorHandler);
        GlobalBus.on("prompt.error", errorHandler);
    }

    // ── registerCallback ──

    @Override
    public void registerCallback(ChatStateCallback callback) {
        this.defaultCallback = callback;
        log.info("AgentRTApi default callback registered");
    }

    // ── promptAsync ──

    @Override
    public void promptAsync(String sessionID, String content, String agent, String modelId) {
        promptAsyncInternal(sessionID, content, agent, modelId,
                null, null, null, null, null, false);
    }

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
    public void promptAsyncSynthetic(String sessionID, String content, String agent, String modelId,
                                     String extraSystemPrompt, String workspaceDir,
                                     String userId, String providerId,
                                     ChatStateCallback callback) {
        promptAsyncSynthetic(sessionID, content, agent, modelId, extraSystemPrompt, workspaceDir,
                userId, providerId, null, callback);
    }

    @Override
    public void promptAsyncSynthetic(String sessionID, String content, String agent, String modelId,
                                     String extraSystemPrompt, String workspaceDir,
                                     String userId, String providerId,
                                     Map<String, Object> syntheticPartMetadata,
                                     ChatStateCallback callback) {
        promptAsyncInternal(sessionID, content, agent, modelId,
                extraSystemPrompt, workspaceDir, userId, providerId,
                callback, true, syntheticPartMetadata);
    }

    private void promptAsyncInternal(String sessionID, String content, String agent, String modelId,
                                     String extraSystemPrompt, String workspaceDir,
                                     String userId, String providerId,
                                     ChatStateCallback callback, boolean synthetic) {
        promptAsyncInternal(sessionID, content, agent, modelId, extraSystemPrompt, workspaceDir,
                userId, providerId, callback, synthetic, null);
    }

    private void promptAsyncInternal(String sessionID, String content, String agent, String modelId,
                                     String extraSystemPrompt, String workspaceDir,
                                     String userId, String providerId,
                                     ChatStateCallback callback, boolean synthetic,
                                     Map<String, Object> syntheticPartMetadata) {
        // 1. per-call 回调存入路由表（覆盖全局默认）
        if (callback != null) {
            sessionCallbacks.put(sessionID, callback);
        }

        // 2. 检查是否有可用回调（全局或 per-call）
        if (findCallback(sessionID) == null) {
            log.debug("No callback registered for session {}, status changes will not be notified", sessionID);
        }

        // 3. 解析工作目录
        String finalWorkspaceDir = resolveWorkspaceDir(workspaceDir, sessionID);

        // 4. 提交到 executor 线程（在 HTTP 线程捕获 userCode，避免 async 丢失 doppel 目录映射）
        final String capturedUserCode = RequestCtx.currentUserCode();
        executor.submit(() -> runWithRequestContext(sessionID, userId, providerId, capturedUserCode, () ->
                InstanceContext.run(finalWorkspaceDir, () -> {
                    try {
                        if (synthetic) {
                            ChatService.INSTANCE.promptSyntheticUser(
                                    sessionID, content, agent, modelId, extraSystemPrompt, syntheticPartMetadata);
                        } else {
                            ChatService.INSTANCE.prompt(
                                    sessionID, content, agent, modelId, extraSystemPrompt);
                        }
                        // onIdle/onError 由永久监听器自动触发
                    } catch (Exception e) {
                        String stackTrace = e.toString();
                        if (e.getCause() != null) stackTrace += " | Cause: " + e.getCause().toString();
                        GlobalBus.INSTANCE.broadcast("prompt_error", Map.of(
                                "type", "prompt_error",
                                "properties", Map.of(
                                        "sessionID", sessionID,
                                        "error", e.getMessage(),
                                        "stackTrace", stackTrace)));
                        log.error("AgentRTApi prompt error (outside MainLoopRunner): {}", stackTrace);
                    }
                })
        ));
    }

    // ── 中止 ──

    @Override
    public void abort(String sessionID) {
        ChatService.INSTANCE.requestAbort(sessionID);
    }

    // ── 状态查询 ──

    @Override
    public SessionStatus getSessionStatus(String sessionID) {
        return SessionService.INSTANCE.getStatus(sessionID);
    }

    @Override
    public Map<String, SessionStatus> getSessionStatuses(List<String> sessionIDs) {
        return SessionService.INSTANCE.getStatuses(sessionIDs);
    }

    // ── 回调查找 ──

    /**
     * 查找会话回调 — per-call override > 全局默认。
     */
    private ChatStateCallback findCallback(String sessionID) {
        ChatStateCallback perCall = sessionCallbacks.get(sessionID);
        if (perCall != null) return perCall;
        return defaultCallback;
    }

    // ── 工具方法 ──

    private static void runWithRequestContext(String sessionId, String userId, String providerId,
                                              String userCode, Runnable action) {
        RequestCtx.runWithContext(sessionId, userId, providerId, userCode, action);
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

    @SuppressWarnings("unchecked")
    private static Map<String, Object> toMap(Object properties) {
        if (properties instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }
}
