package com.winning.ihs.agentrt.sess.content;

import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 记录从非 plan 进入 plan 的会话切换上下文。
 *
 * 目标：
 * - plan_enter 时记录 originAgent
 * - plan_exit 时回切 originAgent，而不是写死 build
 * - 通过 Storage 持久化，降低刷新/重启带来的状态丢失风险
 */
public final class PlanTransitionStore {

    private static final Logger log = LoggerFactory.getLogger(PlanTransitionStore.class);
    private static final ConcurrentHashMap<String, String> ORIGIN_AGENT_BY_SESSION = new ConcurrentHashMap<>();

    private PlanTransitionStore() {
    }

    public static void rememberOriginAgent(String sessionID, String originAgent) {
        if (sessionID == null || sessionID.isBlank()) return;
        if (originAgent == null || originAgent.isBlank()) return;
        String normalized = originAgent.trim();
        ORIGIN_AGENT_BY_SESSION.put(sessionID, normalized);
        write(sessionID, normalized);
    }

    public static String peekOriginAgent(String sessionID) {
        if (sessionID == null || sessionID.isBlank()) return null;
        String cached = ORIGIN_AGENT_BY_SESSION.get(sessionID);
        if (cached != null && !cached.isBlank()) return cached;
        String fromStorage = read(sessionID);
        if (fromStorage != null && !fromStorage.isBlank()) {
            ORIGIN_AGENT_BY_SESSION.put(sessionID, fromStorage);
            return fromStorage;
        }
        return null;
    }

    public static String consumeOriginAgent(String sessionID) {
        if (sessionID == null || sessionID.isBlank()) return null;
        // 先标记已消费，不立即删除——编排器成功启动后才 clear
        String origin = ORIGIN_AGENT_BY_SESSION.get(sessionID);
        if (origin == null || origin.isBlank()) {
            origin = read(sessionID);
        }
        if (origin != null && !origin.isBlank()) {
            // 标记 consumed=true，保留 originAgent 直到编排器确认启动
            writeConsumed(sessionID, origin);
        } else {
            // 无 originAgent，直接清除
            clear(sessionID);
        }
        // 从内存移除（但 Storage 中仍保留 consumed 标记）
        ORIGIN_AGENT_BY_SESSION.remove(sessionID);
        return origin != null && !origin.isBlank() ? origin.trim() : null;
    }

    /** 编排器成功启动后调用——清除 Storage 中已消费的 originAgent */
    public static void confirmConsumedAndClear(String sessionID) {
        clear(sessionID);
    }

    public static void clear(String sessionID) {
        if (sessionID == null || sessionID.isBlank()) return;
        ORIGIN_AGENT_BY_SESSION.remove(sessionID);
        try {
            Storage.remove(new String[]{"plan_transition", sessionID});
        } catch (Exception e) {
            log.debug("clear plan transition failed: sessionID={}, msg={}", sessionID, e.getMessage());
        }
    }

    private static void write(String sessionID, String originAgent) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("originAgent", originAgent);
            payload.put("enteredFromNonPlan", true);
            payload.put("consumed", false);
            payload.put("updatedAt", System.currentTimeMillis());
            Storage.write(new String[]{"plan_transition", sessionID}, payload);
        } catch (Exception e) {
            log.debug("write plan transition failed: sessionID={}, msg={}", sessionID, e.getMessage());
        }
    }

    private static void writeConsumed(String sessionID, String originAgent) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("originAgent", originAgent);
            payload.put("enteredFromNonPlan", true);
            payload.put("consumed", true);
            payload.put("updatedAt", System.currentTimeMillis());
            Storage.write(new String[]{"plan_transition", sessionID}, payload);
        } catch (Exception e) {
            log.debug("write consumed plan transition failed: sessionID={}, msg={}", sessionID, e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private static String read(String sessionID) {
        try {
            Map<String, Object> payload = Storage.read(new String[]{"plan_transition", sessionID}, Map.class);
            if (payload == null) return null;
            Object origin = payload.get("originAgent");
            if (origin == null) return null;
            String agent = String.valueOf(origin).trim();
            return agent.isEmpty() ? null : agent;
        } catch (Storage.NotFoundError ignored) {
            return null;
        } catch (Exception e) {
            log.debug("read plan transition failed: sessionID={}, msg={}", sessionID, e.getMessage());
            return null;
        }
    }
}
