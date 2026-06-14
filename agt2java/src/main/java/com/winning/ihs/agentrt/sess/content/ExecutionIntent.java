package com.winning.ihs.agentrt.sess.content;

import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话级执行意图 — 表达「跑不跑、跑哪些、怎么跑」。
 *
 * 三种触发来源：
 * - MANUAL：用户手动点按钮或调 POST /todo/orchestrate
 * - PLAN_EXIT：plan_enter→plan_exit 自动链
 * - NL_AUTO：自然语言意图（规则层关键词检测 或 todo_orchestrate 工具调用）
 *
 * 持久化到 Storage，防止 JVM 重启丢失。
 */
public final class ExecutionIntent {

    private static final Logger log = LoggerFactory.getLogger(ExecutionIntent.class);

    /** 触发来源 */
    public enum Trigger {
        MANUAL,       // 用户手动
        PLAN_EXIT,    // plan_exit 自动链
        NL_AUTO,      // 自然语言意图
        TOOL          // todo_orchestrate 工具显式调用
    }

    /** 执行范围 */
    public enum Scope {
        ALL,          // 全部 pending
        RESUME,       // 从当前 in_progress 续跑
        COUNT,        // 前 N 条 pending
        RANDOM,       // 随机 N 条 pending
        IDS           // 指定 id 子集
    }

    /** 意图数据模型 */
    public static class Info {
        private String sessionId;
        private boolean autoExecute;
        private Trigger trigger;
        private Scope scope;
        private Integer count;
        private List<String> todoIds;
        private String agent;
        private String originAgent;
        private boolean consumed;
        private long createdAt;

        public Info() { }

        public String getSessionId() { return sessionId; }
        public void setSessionId(String sessionId) { this.sessionId = sessionId; }
        public boolean isAutoExecute() { return autoExecute; }
        public void setAutoExecute(boolean autoExecute) { this.autoExecute = autoExecute; }
        public Trigger getTrigger() { return trigger; }
        public void setTrigger(Trigger trigger) { this.trigger = trigger; }
        public Scope getScope() { return scope; }
        public void setScope(Scope scope) { this.scope = scope; }
        public Integer getCount() { return count; }
        public void setCount(Integer count) { this.count = count; }
        public List<String> getTodoIds() { return todoIds; }
        public void setTodoIds(List<String> todoIds) { this.todoIds = todoIds; }
        public String getAgent() { return agent; }
        public void setAgent(String agent) { this.agent = agent; }
        public String getOriginAgent() { return originAgent; }
        public void setOriginAgent(String originAgent) { this.originAgent = originAgent; }
        public boolean isConsumed() { return consumed; }
        public void setConsumed(boolean consumed) { this.consumed = consumed; }
        public long getCreatedAt() { return createdAt; }
        public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    }

    // 内存缓存
    private static final ConcurrentHashMap<String, Info> INTENT_BY_SESSION = new ConcurrentHashMap<>();

    private ExecutionIntent() { }

    /** 写入/更新意图（内存 + Storage） */
    public static void put(Info intent) {
        if (intent == null || intent.getSessionId() == null || intent.getSessionId().isBlank()) return;
        if (intent.getCreatedAt() <= 0) {
            intent.setCreatedAt(System.currentTimeMillis());
        }
        INTENT_BY_SESSION.put(intent.getSessionId(), intent);
        write(intent);
    }

    /** 查询意图（内存优先 → Storage 兜底） */
    public static Info get(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return null;
        Info cached = INTENT_BY_SESSION.get(sessionId);
        if (cached != null) return cached;
        Info fromStorage = read(sessionId);
        if (fromStorage != null) {
            INTENT_BY_SESSION.put(sessionId, fromStorage);
            return fromStorage;
        }
        return null;
    }

    /** 标记已消费（不删除，留回退能力） */
    public static void markConsumed(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        Info intent = INTENT_BY_SESSION.get(sessionId);
        if (intent == null) {
            intent = read(sessionId);
        }
        if (intent == null) return;
        intent.setConsumed(true);
        INTENT_BY_SESSION.put(sessionId, intent);
        write(intent);
    }

    /** 清除意图（编排器成功启动后调用） */
    public static void clear(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        INTENT_BY_SESSION.remove(sessionId);
        try {
            Storage.remove(new String[]{"execution_intent", sessionId});
        } catch (Exception e) {
            log.debug("clear execution intent failed: sessionID={}, msg={}", sessionId, e.getMessage());
        }
    }

    /** 查询未消费的自动执行意图 */
    public static Info getUnconsumedAutoIntent(String sessionId) {
        Info intent = get(sessionId);
        if (intent == null) return null;
        if (intent.isConsumed()) return null;
        if (!intent.isAutoExecute()) return null;
        return intent;
    }

    private static void write(Info intent) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("sessionId", intent.getSessionId());
            payload.put("autoExecute", intent.isAutoExecute());
            payload.put("trigger", intent.getTrigger() != null ? intent.getTrigger().name() : null);
            payload.put("scope", intent.getScope() != null ? intent.getScope().name() : null);
            payload.put("count", intent.getCount());
            payload.put("todoIds", intent.getTodoIds());
            payload.put("agent", intent.getAgent());
            payload.put("originAgent", intent.getOriginAgent());
            payload.put("consumed", intent.isConsumed());
            payload.put("createdAt", intent.getCreatedAt());
            Storage.write(new String[]{"execution_intent", intent.getSessionId()}, payload);
        } catch (Exception e) {
            log.debug("write execution intent failed: sessionID={}, msg={}", intent.getSessionId(), e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private static Info read(String sessionId) {
        try {
            Map<String, Object> payload = Storage.read(new String[]{"execution_intent", sessionId}, Map.class);
            if (payload == null) return null;
            Info info = new Info();
            info.setSessionId(sessionId);
            info.setAutoExecute(Boolean.TRUE.equals(payload.get("autoExecute")));
            info.setTrigger(parseTrigger((String) payload.get("trigger")));
            info.setScope(parseScope((String) payload.get("scope")));
            info.setCount(payload.get("count") != null ? ((Number) payload.get("count")).intValue() : null);
            info.setTodoIds(payload.get("todoIds") instanceof List ? (List<String>) payload.get("todoIds") : null);
            info.setAgent((String) payload.get("agent"));
            info.setOriginAgent((String) payload.get("originAgent"));
            info.setConsumed(Boolean.TRUE.equals(payload.get("consumed")));
            info.setCreatedAt(payload.get("createdAt") != null ? ((Number) payload.get("createdAt")).longValue() : 0);
            return info;
        } catch (Storage.NotFoundError ignored) {
            return null;
        } catch (Exception e) {
            log.debug("read execution intent failed: sessionID={}, msg={}", sessionId, e.getMessage());
            return null;
        }
    }

    private static Trigger parseTrigger(String name) {
        if (name == null) return null;
        try { return Trigger.valueOf(name); } catch (IllegalArgumentException e) { return null; }
    }

    private static Scope parseScope(String name) {
        if (name == null) return null;
        try { return Scope.valueOf(name); } catch (IllegalArgumentException e) { return null; }
    }
}
