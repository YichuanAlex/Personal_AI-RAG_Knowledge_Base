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
 * - plan_enter 时记录 originAgent 与触发 plan 的原始用户诉求
 * - plan_exit 时回切 originAgent，而不是写死 build
 * - 通过 Storage 持久化，降低刷新/重启带来的状态丢失风险
 */
public final class PlanTransitionStore {

    private static final Logger log = LoggerFactory.getLogger(PlanTransitionStore.class);
    private static final ConcurrentHashMap<String, String> ORIGIN_AGENT_BY_SESSION = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, String> ENTER_REQUEST_BY_SESSION = new ConcurrentHashMap<>();

    private PlanTransitionStore() {
    }

    public static void rememberOriginAgent(String sessionID, String originAgent) {
        if (sessionID == null || sessionID.isBlank()) return;
        if (originAgent == null || originAgent.isBlank()) return;
        String normalized = originAgent.trim();
        ORIGIN_AGENT_BY_SESSION.put(sessionID, normalized);
        write(sessionID, normalized, peekEnterRequest(sessionID), false);
    }

    /** plan_enter 时一并记录 originAgent 与原始用户诉求。 */
    public static void rememberPlanEnter(String sessionID, String originAgent, String enterRequest) {
        if (sessionID == null || sessionID.isBlank()) return;
        if (originAgent != null && !originAgent.isBlank()) {
            ORIGIN_AGENT_BY_SESSION.put(sessionID, originAgent.trim());
        }
        if (enterRequest != null && !enterRequest.isBlank()) {
            ENTER_REQUEST_BY_SESSION.put(sessionID, enterRequest.trim());
        }
        write(sessionID,
                originAgent != null ? originAgent.trim() : peekOriginAgent(sessionID),
                enterRequest != null ? enterRequest.trim() : null,
                false);
    }

    public static String peekOriginAgent(String sessionID) {
        if (sessionID == null || sessionID.isBlank()) return null;
        String cached = ORIGIN_AGENT_BY_SESSION.get(sessionID);
        if (cached != null && !cached.isBlank()) return cached;
        Payload payload = readPayload(sessionID);
        if (payload != null && payload.originAgent != null && !payload.originAgent.isBlank()) {
            ORIGIN_AGENT_BY_SESSION.put(sessionID, payload.originAgent);
            if (payload.enterRequest != null && !payload.enterRequest.isBlank()) {
                ENTER_REQUEST_BY_SESSION.put(sessionID, payload.enterRequest);
            }
            return payload.originAgent;
        }
        return null;
    }

    public static String peekEnterRequest(String sessionID) {
        if (sessionID == null || sessionID.isBlank()) return null;
        String cached = ENTER_REQUEST_BY_SESSION.get(sessionID);
        if (cached != null && !cached.isBlank()) return cached;
        Payload payload = readPayload(sessionID);
        if (payload != null && payload.enterRequest != null && !payload.enterRequest.isBlank()) {
            ENTER_REQUEST_BY_SESSION.put(sessionID, payload.enterRequest);
            return payload.enterRequest;
        }
        return null;
    }

    public static String consumeOriginAgent(String sessionID) {
        if (sessionID == null || sessionID.isBlank()) return null;
        String origin = ORIGIN_AGENT_BY_SESSION.get(sessionID);
        if (origin == null || origin.isBlank()) {
            Payload payload = readPayload(sessionID);
            origin = payload != null ? payload.originAgent : null;
        }
        String enterRequest = peekEnterRequest(sessionID);
        if (origin != null && !origin.isBlank()) {
            writeConsumed(sessionID, origin, enterRequest);
        } else {
            clear(sessionID);
        }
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
        ENTER_REQUEST_BY_SESSION.remove(sessionID);
        try {
            Storage.remove(new String[]{"plan_transition", sessionID});
        } catch (Exception e) {
            log.debug("clear plan transition failed: sessionID={}, msg={}", sessionID, e.getMessage());
        }
    }

    private static void write(String sessionID, String originAgent, String enterRequest, boolean consumed) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("originAgent", originAgent);
            payload.put("enteredFromNonPlan", true);
            payload.put("consumed", consumed);
            if (enterRequest != null && !enterRequest.isBlank()) {
                payload.put("enterRequest", enterRequest);
            }
            payload.put("updatedAt", System.currentTimeMillis());
            Storage.write(new String[]{"plan_transition", sessionID}, payload);
        } catch (Exception e) {
            log.debug("write plan transition failed: sessionID={}, msg={}", sessionID, e.getMessage());
        }
    }

    private static void writeConsumed(String sessionID, String originAgent, String enterRequest) {
        write(sessionID, originAgent, enterRequest, true);
    }

    private record Payload(String originAgent, String enterRequest) {
    }

    @SuppressWarnings("unchecked")
    private static Payload readPayload(String sessionID) {
        try {
            Map<String, Object> payload = Storage.read(new String[]{"plan_transition", sessionID}, Map.class);
            if (payload == null) return null;
            Object origin = payload.get("originAgent");
            Object request = payload.get("enterRequest");
            String agent = origin != null ? String.valueOf(origin).trim() : null;
            String enterRequest = request != null ? String.valueOf(request).trim() : null;
            if ((agent == null || agent.isEmpty()) && (enterRequest == null || enterRequest.isEmpty())) {
                return null;
            }
            return new Payload(
                    agent == null || agent.isEmpty() ? null : agent,
                    enterRequest == null || enterRequest.isEmpty() ? null : enterRequest
            );
        } catch (Storage.NotFoundError ignored) {
            return null;
        } catch (Exception e) {
            log.debug("read plan transition failed: sessionID={}, msg={}", sessionID, e.getMessage());
            return null;
        }
    }
}
