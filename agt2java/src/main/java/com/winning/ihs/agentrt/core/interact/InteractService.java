package com.winning.ihs.agentrt.core.interact;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.BusEvent;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 统一交互服务 — 替代原有 QuestionService / SurfaceService。
 * 对应 TS InteractService.ts 1:1。
 *
 * 核心变化：不再使用 CompletableFuture 阻塞，改为持久化状态机 + Agent Turn 挂起/恢复。
 */
public class InteractService {
    public InteractService() { INSTANCE = this; }
    public static volatile InteractService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(InteractService.class);
    private InteractStore store;                   // 交互请求持久化存储
    private final ExecutorService resumeExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "resume-worker"); // 恢复工作线程
        t.setDaemon(true);                         // 守护线程，随主线程退出
        return t;
    });

    /** 初始化 store（由调用方在启动时调用） */
    public void init(AgentRTProp props) {
        String mode = props.getDeployment().getMode();
        if ("cluster".equals(mode)) {
            this.store = new PgInteractStore();
        } else {
            this.store = new FileInteractStore();
        }
        log.info("InteractService initialized with {}", store.getClass().getSimpleName());
    }

    public InteractStore getStore() { return store; }

    // ===== 事件定义 =====

    public static final BusEvent.Definition<InteractRequest> Asked =
            BusEvent.define("interact.asked", InteractRequest.class);

    public static final BusEvent.Definition<Map<String, Object>> Replied =
            BusEvent.define("interact.replied", (Class<Map<String, Object>>) (Class<?>) Map.class);

    public static final BusEvent.Definition<Map<String, Object>> Rejected =
            BusEvent.define("interact.rejected", (Class<Map<String, Object>>) (Class<?>) Map.class);

    /** 交互超时 — TS InteractEvent.TimedOut（当前仅定义，暂无触发器） */
    public static final BusEvent.Definition<Map<String, Object>> TimedOut =
            BusEvent.define("interact.timed_out", (Class<Map<String, Object>>) (Class<?>) Map.class);

    /**
     * 发起交互请求。
     * 不再创建 CompletableFuture -- 调用方应返回 {__suspend: true} 结束当前 turn。
     */
    public InteractRequest request(String sessionID, String type, Map<String, Object> payload,
                                    InteractRequest.ToolContext toolContext, String surfaceId) {
        InteractRequest req = InteractRequest.create(sessionID, type, payload, toolContext, surfaceId);
        log.info("interaction requested", Map.of("requestID", req.getRequestID(), "type", type, "sessionID", sessionID));
        store.create(req);
        Bus.publish(Asked, req);
        return req;
    }

    /** 用户回复 */
    public boolean reply(String requestID, Map<String, Object> data) {
        long now = System.currentTimeMillis();
        boolean updated = store.update(requestID, "replied", data, now);
        if (!updated) {
            log.warn("reply for unknown or already-handled request", Map.of("requestID", requestID));
            return false;
        }

        InteractRequest req = store.get(requestID);
        if (req == null) return false;

        Bus.publish(Replied, Map.of("sessionID", req.getSessionID(), "requestID", requestID, "type", req.getType()));

        // 异步触发 Agent 恢复（对应 TS setImmediate）
        // NOTE: ResumeWorker 将在后续任务中创建，当前为占位提交。
        resumeExecutor.submit(() -> {
            try {
                ResumeWorker.enqueue(req, "replied");
            } catch (Exception e) {
                log.error("resume failed", Map.of("requestID", requestID, "error", e.getMessage()));
            }
        });
        return true;
    }

    /** 用户拒绝 */
    public boolean reject(String requestID) {
        long now = System.currentTimeMillis();
        boolean updated = store.update(requestID, "rejected", null, now);
        if (!updated) {
            log.warn("reject for unknown or already-handled request", Map.of("requestID", requestID));
            return false;
        }

        InteractRequest req = store.get(requestID);
        if (req == null) return false;

        Bus.publish(Rejected, Map.of("sessionID", req.getSessionID(), "requestID", requestID, "type", req.getType()));

        resumeExecutor.submit(() -> {
            try {
                ResumeWorker.enqueue(req, "rejected");
            } catch (Exception e) {
                log.error("reject resume failed", Map.of("requestID", requestID, "error", e.getMessage()));
            }
        });
        return true;
    }

    public List<InteractRequest> listBySession(String sessionID) {
        return store.listBySession(sessionID);
    }

    public List<InteractRequest> listPending() {
        return store.listPending();
    }
}