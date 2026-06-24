package com.winning.ihs.agentrt.sess.content;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话级执行意图 — 表达「跑不跑、跑哪些、怎么跑」。
 *
 * 进程内临时状态，不落盘；JVM 重启后不恢复，待办列表仍由 {@link SessionTodo} 持久化。
 *
 * 触发来源：
 * - MANUAL：用户手动点按钮或调 POST /todo/orchestrate
 * - NL_AUTO：自然语言意图（规则层关键词检测）
 * - TOOL：todo_orchestrate 工具显式调用
 * - AGENT_TODO：助手自发 todo_add 自动推进
 */
public final class ExecutionIntent {

    /** 触发来源 */
    public enum Trigger {
        MANUAL,       // 用户手动
        NL_AUTO,      // 自然语言意图
        TOOL,         // todo_orchestrate 工具显式调用
        AGENT_TODO    // 助手自发 todo_add 自动推进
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

    private static final ConcurrentHashMap<String, Info> INTENT_BY_SESSION = new ConcurrentHashMap<>();

    private ExecutionIntent() { }

    /** 写入/更新意图（仅内存） */
    public static void put(Info intent) {
        if (intent == null || intent.getSessionId() == null || intent.getSessionId().isBlank()) return;
        if (intent.getCreatedAt() <= 0) {
            intent.setCreatedAt(System.currentTimeMillis());
        }
        INTENT_BY_SESSION.put(intent.getSessionId(), intent);
    }

    /** 查询意图 */
    public static Info get(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return null;
        return INTENT_BY_SESSION.get(sessionId);
    }

    /** 标记已消费（不删除，留回退能力） */
    public static void markConsumed(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        Info intent = INTENT_BY_SESSION.get(sessionId);
        if (intent == null) return;
        intent.setConsumed(true);
    }

    /** 清除意图（编排结束或 reset 时调用） */
    public static void clear(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        INTENT_BY_SESSION.remove(sessionId);
    }

    /** 查询未消费的自动执行意图 */
    public static Info getUnconsumedAutoIntent(String sessionId) {
        Info intent = get(sessionId);
        if (intent == null) return null;
        if (intent.isConsumed()) return null;
        if (!intent.isAutoExecute()) return null;
        return intent;
    }
}
