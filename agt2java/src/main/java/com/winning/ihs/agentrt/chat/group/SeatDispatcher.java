package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 群组异步叫席 — 在主会话以 synthetic user 触发下一席 MainLoop。
 */
public final class SeatDispatcher {

    private static final Logger log = LoggerFactory.getLogger(SeatDispatcher.class);
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "group-prompt");
        t.setDaemon(true);
        return t;
    });
    /** 同 session 串行 runPrompt，避免多条 synthetic user 在 mutex 释放边界并发入队。 */
    private static final ConcurrentHashMap<String, Object> SESSION_SERIAL = new ConcurrentHashMap<>();

    private SeatDispatcher() {}

    private static Object sessionLock(String sessionId) {
        return SESSION_SERIAL.computeIfAbsent(sessionId, k -> new Object());
    }

    public static void promptSyntheticUserAsync(
            String sessionId, String content, String agent, String modelId) {
        promptSyntheticUserAsync(sessionId, content, agent, modelId, null);
    }

    public static void promptGroupOrchSeatAsync(
            String sessionId, String content, String agent, String modelId, String seatId,
            String extraSystemPrompt) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("kind", GroupOrchTurn.ORCH_USER_META_KIND);
        if (seatId != null && !seatId.isBlank()) {
            meta.put("seatId", seatId.trim());
        }
        promptSyntheticUserAsync(sessionId, content, agent, modelId, meta, extraSystemPrompt);
    }

    public static void promptSyntheticUserAsync(
            String sessionId, String content, String agent, String modelId,
            Map<String, Object> syntheticPartMetadata) {
        promptSyntheticUserAsync(sessionId, content, agent, modelId, syntheticPartMetadata, null);
    }

    public static void promptSyntheticUserAsync(
            String sessionId, String content, String agent, String modelId,
            Map<String, Object> syntheticPartMetadata, String extraSystemPrompt) {
        if (sessionId == null || sessionId.isBlank()) return;
        String userId = RequestCtx.currentUserId();
        String providerId = RequestCtx.currentProviderId();
        String workspaceDir = RequestCtx.sessionDirectory();
        String resolvedModel = modelId != null && !modelId.isBlank()
                ? modelId
                : ChatModelFactory.INSTANCE.getDefaultModelId();
        EXECUTOR.submit(() -> {
            synchronized (sessionLock(sessionId)) {
                runPrompt(sessionId, content, agent, resolvedModel, userId, providerId,
                        workspaceDir, syntheticPartMetadata, extraSystemPrompt);
            }
        });
    }

    private static void runPrompt(
            String sessionId,
            String content,
            String agent,
            String modelId,
            String userId,
            String providerId,
            String workspaceDir,
            Map<String, Object> syntheticPartMetadata,
            String extraSystemPrompt) {
        RequestCtx.setCurrent(sessionId, userId, providerId);
        try {
            InstanceContext.run(workspaceDir, () -> {
                try {
                    ChatService.INSTANCE.promptSyntheticUser(
                            sessionId, content, agent, modelId, extraSystemPrompt, syntheticPartMetadata);
                } catch (Exception e) {
                    log.error("Group prompt async failed session={} agent={}: {}",
                            sessionId, agent, e.getMessage(), e);
                    if (SessionStateTracker.INSTANCE != null) {
                        SessionStateTracker.INSTANCE.finish(sessionId);
                    }
                }
            });
        } finally {
            RequestCtx.clear();
        }
    }
}
