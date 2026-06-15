package com.winning.ihs.agentrt.sess.content;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.Todo;
import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.BusEvent;
import com.winning.ihs.agentrt.core.shedule.TodoCleanupScheduler;
import com.winning.ihs.agentrt.core.project.Storage;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// 会话待办事项服务，管理待办事项的创建、更新和获取，对应 TS 侧的 SessionTodo
// standalone 模式写 JSON 文件到 {sessionDir}/todo/{sessionID}.json
// cluster 模式写 agentrt_todo：todo_add 逐条 INSERT；全量替换走 update（delete+insert）
public class SessionTodo {

    private static final Logger log = LoggerFactory.getLogger(SessionTodo.class);

    // 待办事项信息内部类，对齐 TS Todo.Info：content/status/priority/source + id
    public static class Info {
        private String id; // 唯一标识，UUID 自动生成
        private String content; // 待办事项内容
        private String status; // 待办事项状态: pending/in_progress/completed/cancelled
        private String priority; // 待办事项优先级: high/medium/low
        private String source; // 待办来源: plan(需用户确认) / skill(自动执行)
        private Long updatedAt; // 最后更新时间（completed 时作为完成时间戳）

        public Info() { }

        public Info(String content) {
            this.id = UUID.randomUUID().toString();
            this.content = content;
        }

        public String getId() { return this.id; }
        public void setId(String id) { this.id = id; }
        public String getContent() { return this.content; }
        public void setContent(String content) { this.content = content; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getPriority() { return priority; }
        public void setPriority(String priority) { this.priority = priority; }
        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }
        public Long getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(Long updatedAt) { this.updatedAt = updatedAt; }
    }

    // 待办事项更新事件定义
    public static final BusEvent.Definition<UpdatedPayload> EventUpdated = BusEvent.define(
            "todo.updated",
            UpdatedPayload.class
    );

    // 待办事项更新事件载荷内部类
    public static class UpdatedPayload {
        private String sessionID; // 所属会话标识
        private List<Info> todos; // 更新后的待办事项列表

        public UpdatedPayload() { }

        public UpdatedPayload(String sessionID) {
            this.sessionID = sessionID;
        }

        public String getSessionID() { return this.sessionID; }
        public void setSessionID(String sessionID) { this.sessionID = sessionID; }
        public List<Info> getTodos() { return todos; }
        public void setTodos(List<Info> todos) { this.todos = todos; }

        public static Builder builder() { return new Builder(); }

        // 待办事项更新事件载荷构建器内部类
        public static class Builder {
            private String sessionID;
            private List<Info> todos;

            public Builder() { }

            public Builder sessionID(String sessionID) { this.sessionID = sessionID; return this; }
            public Builder todos(List<Info> todos) { this.todos = todos; return this; }
            public UpdatedPayload build() {
                UpdatedPayload payload = new UpdatedPayload(sessionID);
                payload.setTodos(todos);
                return payload;
            }
        }
    }

    // 内存存储：会话标识 -> 待办事项列表
    private static final ConcurrentHashMap<String, List<Info>> todoStore =
            new ConcurrentHashMap<>();
    // 会话级状态锁：保证同一 session 的待办状态更新串行执行
    private static final ConcurrentHashMap<String, Object> SESSION_LOCKS =
            new ConcurrentHashMap<>();

    public static List<Info> currentTodos(String sessionID) {
        return resolveTodos(todoStore.get(sessionID));
    }

    // 安全解析待办列表，null 时返回空列表
    private static List<Info> resolveTodos(List<Info> x) {
        return x != null ? x : List.of();
    }

    // 更新指定会话的待办事项：存入内存 + 按部署模式持久化 + 发布更新事件
    // 对齐 TS: standalone 写文件，cluster 写数据库（delete+insert）
    public static void update(String sessionID, List<Info> todos) {
        synchronized (lockForSession(sessionID)) {
            List<Info> normalized = todos != null ? new ArrayList<>(todos) : new ArrayList<>();
            Set<String> reservedIds = new HashSet<>();
            for (Info info : normalized) {
                if (info != null && info.getId() != null && !info.getId().isBlank()) {
                    reservedIds.add(info.getId());
                }
            }
            for (Info item : normalized) {
                if (item == null) continue;
                ensureTodoId(item, reservedIds);
                reservedIds.add(item.getId());
            }
            normalized = normalizeSingleInProgress(sessionID, normalized);
            normalized = normalizeSequentialProgress(sessionID, normalized);
            todoStore.put(sessionID, normalized);

            if (Storage.isDisk()) {
                // standalone：写 JSON 文件到 {sessionDir}/todo/{sessionID}.json
                Storage.write(new String[]{"todo", sessionID}, normalized);
            } else {
                // cluster：写数据库（delete+insert，对齐 TS Todo.update）
                writeTodoToDb(sessionID, normalized);
                // cluster + sessionDisk=true 时，同时写文件（兼容旧行为）
                if (Storage.shouldWriteSessionToDisk()) {
                    Storage.write(new String[]{"todo", sessionID}, normalized);
                }
            }

            Bus.publish(EventUpdated, UpdatedPayload.builder()
                    .sessionID(sessionID)
                    .todos(normalized)
                    .build());

            maybeScheduleSessionDeletion(sessionID, normalized);
        }
    }

    /**
     * 向会话追加待办（不删除已有条目）。内存追加；cluster 仅 INSERT 新行；standalone 写回完整 JSON。
     *
     * @return 追加后的完整列表
     */
    public static List<Info> add(String sessionID, List<Info> items) {
        synchronized (lockForSession(sessionID)) {
            if (items == null || items.isEmpty()) {
                return resolveTodos(get(sessionID));
            }
            List<Info> current = new ArrayList<>(get(sessionID));
            Set<String> existingIds = new HashSet<>();
            for (Info info : current) {
                if (info != null && info.getId() != null && !info.getId().isBlank()) {
                    existingIds.add(info.getId());
                }
            }

            long now = System.currentTimeMillis();
            List<Info> inserted = new ArrayList<>();
            for (Info item : items) {
                if (item == null) continue;
                ensureTodoId(item, existingIds);
                existingIds.add(item.getId());
                if (item.getUpdatedAt() == null) {
                    item.setUpdatedAt(now);
                }
                current.add(item);
                inserted.add(item);
            }
            if (inserted.isEmpty()) {
                return resolveTodos(current);
            }

            List<Info> normalized = normalizeSingleInProgress(sessionID, current);
            todoStore.put(sessionID, normalized);

            int startPosition = normalized.size() - inserted.size();
            if (Storage.isDisk()) {
                Storage.write(new String[]{"todo", sessionID}, normalized);
            } else {
                insertTodosToDb(sessionID, inserted, startPosition);
                if (Storage.shouldWriteSessionToDisk()) {
                    Storage.write(new String[]{"todo", sessionID}, normalized);
                }
            }

            Bus.publish(EventUpdated, UpdatedPayload.builder()
                    .sessionID(sessionID)
                    .todos(normalized)
                    .build());

            maybeScheduleSessionDeletion(sessionID, normalized);
            return normalized;
        }
    }

    // 获取指定会话的待办事项列表
    // 优先从内存读取，miss 时按部署模式从持久化层回填；加载后清理过期 completed 并重调度未过期项
    public static List<Info> get(String sessionID) {
        synchronized (lockForSession(sessionID)) {
            List<Info> todos = todoStore.get(sessionID);
            if (todos == null) {
                todos = Storage.isDisk()
                        ? loadTodoFromFile(sessionID)
                        : loadTodoFromDb(sessionID);
            }
            return reconcileCompletedDeletion(sessionID, todos);
        }
    }

    // standalone: 从 JSON 文件读取 todo 列表
    // Storage.read 返回 List<LinkedHashMap>，需手动转换为 List<Info>
    private static List<Info> loadTodoFromFile(String sessionID) {
        try {
            Object raw = Storage.read(new String[]{"todo", sessionID}, Object.class);
            List<Info> result = new ArrayList<>();
            if (raw instanceof List<?> list) {
                for (Object item : list) {
                    if (!(item instanceof Map<?, ?>)) continue;
                    Map<?, ?> map = (Map<?, ?>) item;
                    Info info = new Info();
                    info.setId(map.containsKey("id") ? String.valueOf(map.get("id")) : UUID.randomUUID().toString());
                    info.setContent(map.containsKey("content") ? String.valueOf(map.get("content")) : "");
                    info.setStatus(map.containsKey("status") ? String.valueOf(map.get("status")) : "pending");
                    info.setPriority(map.containsKey("priority") ? String.valueOf(map.get("priority")) : "medium");
                    info.setSource(map.containsKey("source") ? String.valueOf(map.get("source")) : null);
                    if (map.containsKey("updatedAt") && map.get("updatedAt") != null) {
                        info.setUpdatedAt(parseUpdatedAt(map.get("updatedAt")));
                    }
                    result.add(info);
                }
            }
            if (!result.isEmpty()) {
                todoStore.put(sessionID, result);
            }
            return result;
        } catch (Exception e) {
            return List.of();
        }
    }

    // cluster: 从数据库读取 todo 列表
    private static List<Info> loadTodoFromDb(String sessionID) {
        try {
            List<Todo> rows = MapperHolder.INSTANCE.todoMapper.listBySession(sessionID);
            List<Info> result = new ArrayList<>();
            for (Todo row : rows) {
                Info info = new Info();
                info.setId(row.getId() != null ? row.getId() : UUID.randomUUID().toString());
                info.setContent(row.getContent());
                info.setStatus(row.getStatus());
                info.setPriority(row.getPriority());
                info.setSource(row.getSource());
                info.setUpdatedAt(row.getUpdatedAt());
                result.add(info);
            }
            if (!result.isEmpty()) {
                todoStore.put(sessionID, result);
            }
            return result;
        } catch (Exception e) {
            log.warn("loadTodoFromDb failed: {}", e.getMessage());
            return List.of();
        }
    }

    // cluster: 全量覆写（delete+insert），仅供 update / 前端 PUT 全量同步等场景
    private static void writeTodoToDb(String sessionID, List<Info> todos) {
        try {
            if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.todoMapper == null) {
                log.warn("writeTodoToDb skipped: todoMapper unavailable, sessionID={}", sessionID);
                return;
            }
            MapperHolder.INSTANCE.todoMapper.deleteBySession(sessionID);
            insertTodosToDb(sessionID, todos, 0);
        } catch (Exception e) {
            log.error("writeTodoToDb failed: {}", e.getMessage());
        }
    }

    /** cluster: 仅 INSERT 新行，不删已有记录（todo_add 追加路径） */
    private static void insertTodosToDb(String sessionID, List<Info> todos, int startPosition) {
        if (todos == null || todos.isEmpty()) return;
        try {
            if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.todoMapper == null) {
                log.warn("insertTodosToDb skipped: todoMapper unavailable, sessionID={}", sessionID);
                return;
            }
            long now = System.currentTimeMillis();
            for (int i = 0; i < todos.size(); i++) {
                Info info = todos.get(i);
                if (info == null) continue;
                ensureTodoId(info, Set.of());
                Todo row = new Todo();
                row.setId(info.getId());
                row.setSessionId(sessionID);
                row.setContent(info.getContent());
                row.setStatus(info.getStatus());
                row.setPriority(info.getPriority());
                row.setSource(info.getSource());
                row.setPosition(startPosition + i);
                row.setCreatedAt(now);
                row.setUpdatedAt(info.getUpdatedAt() != null ? info.getUpdatedAt() : now);
                MapperHolder.INSTANCE.todoMapper.insert(row);
            }
        } catch (Exception e) {
            log.error("insertTodosToDb failed: {}", e.getMessage());
        }
    }

    private static void ensureTodoId(Info info, Set<String> reservedIds) {
        if (info == null) return;
        if (info.getId() == null || info.getId().isBlank()) {
            info.setId(UUID.randomUUID().toString());
        }
        while (reservedIds.contains(info.getId())) {
            info.setId(UUID.randomUUID().toString());
        }
    }

    // 逐条更新指定会话中某条待办的状态，其余条目不变
    // index 为待办列表中的位置（从 0 开始），newStatus 为新状态
    // 触发内存更新 + 持久化 + Bus 事件推送
    public static void updateStatus(String sessionID, int index, String newStatus) {
        synchronized (lockForSession(sessionID)) {
            List<Info> current = get(sessionID);
            if (current == null || current.isEmpty() || index < 0 || index >= current.size()) {
                log.warn("updateStatus: invalid session or index, sessionID={}, index={}, size={}",
                        sessionID, index, current == null ? 0 : current.size());
                return;
            }
            // 约束：同一会话只允许一条 in_progress
            if ("in_progress".equals(newStatus)) {
                for (int i = 0; i < current.size(); i++) {
                    if (i == index) continue;
                    if ("in_progress".equals(current.get(i).getStatus())) {
                        log.warn("updateStatus rejected: sessionID={}, index={}, another in_progress index={}",
                                sessionID, index, i);
                        return;
                    }
                }
            }
            List<Info> updated = new ArrayList<>(current);
            Info target = updated.get(index);
            target.setStatus(newStatus);
            if ("completed".equals(newStatus)) {
                target.setUpdatedAt(System.currentTimeMillis());
            }
            updated = normalizeSingleInProgress(sessionID, updated);

            // 全量持久化（复用 update 逻辑，但内存中只有一条状态变了）
            todoStore.put(sessionID, updated);

            if (Storage.isDisk()) {
                Storage.write(new String[]{"todo", sessionID}, updated);
            } else {
                writeTodoToDb(sessionID, updated);
                if (Storage.shouldWriteSessionToDisk()) {
                    Storage.write(new String[]{"todo", sessionID}, updated);
                }
            }

            Bus.publish(EventUpdated, UpdatedPayload.builder()
                    .sessionID(sessionID)
                    .todos(updated)
                    .build());

            maybeScheduleSessionDeletion(sessionID, updated);
        }
    }

    // 按 todoId 更新指定会话中某条待办的状态，其余条目不变
    // 触发内存更新 + 单行 DB UPDATE + Bus 事件推送
    // 约束：同一会话只能有一条 in_progress，标新 in_progress 时必须先完成/取消旧的
    public static UpdateResult updateStatusById(String sessionID, String todoId, String newStatus) {
        synchronized (lockForSession(sessionID)) {
            List<Info> current = get(sessionID);
            if (current == null || current.isEmpty()) {
                log.warn("updateStatusById: no todos for sessionID={}", sessionID);
                return UpdateResult.error("no todos for session");
            }

            Info target = null;
            for (Info info : current) {
                if (info.getId() != null && info.getId().equals(todoId)) {
                    target = info;
                    break;
                }
            }
            if (target == null) {
                log.warn("updateStatusById: todoId={} not found in sessionID={}", todoId, sessionID);
                return UpdateResult.error("todoId not found: " + todoId);
            }

            int targetIdx = indexOfTodo(current, todoId);
            if ("completed".equals(newStatus) || "complete".equals(newStatus) || "done".equals(newStatus)) {
                String orderErr = validateSequentialComplete(current, targetIdx, todoId);
                if (orderErr != null) {
                    log.warn("updateStatusById rejected: sessionID={}, todoId={}, reason={}", sessionID, todoId, orderErr);
                    return UpdateResult.error(orderErr);
                }
            }

            // 约束：同一会话只能一条 in_progress
            if ("in_progress".equals(newStatus)) {
                for (Info info : current) {
                    if (info != target && "in_progress".equals(info.getStatus())) {
                        String err = "Cannot mark in_progress: another todo is already in_progress (id=" + info.getId() + ", content=" + info.getContent() + "). Complete or cancel it first.";
                        log.warn("updateStatusById rejected: sessionID={}, todoId={}, reason={}", sessionID, todoId, err);
                        return UpdateResult.error(err);
                    }
                }
                String orderErr = validateSequentialInProgress(current, targetIdx);
                if (orderErr != null) {
                    log.warn("updateStatusById rejected: sessionID={}, todoId={}, reason={}", sessionID, todoId, orderErr);
                    return UpdateResult.error(orderErr);
                }
            }

            if (Storage.isDisk()) {
                if ("completed".equals(newStatus)) {
                    target.setUpdatedAt(System.currentTimeMillis());
                }
                target.setStatus(newStatus);
                Storage.write(new String[]{"todo", sessionID}, current);
            } else {
                long completedAt = System.currentTimeMillis();
                boolean ok = writeTodoStatusToDb(sessionID, todoId, newStatus, completedAt);
                if (!ok) {
                    return UpdateResult.error("todo status update failed in db");
                }
                target.setStatus(newStatus);
                if ("completed".equals(newStatus)) {
                    target.setUpdatedAt(completedAt);
                }
                if (Storage.shouldWriteSessionToDisk()) {
                    Storage.write(new String[]{"todo", sessionID}, current);
                }
            }

            current = normalizeSingleInProgress(sessionID, current);
            current = normalizeSequentialProgress(sessionID, current);
            todoStore.put(sessionID, current);
            Bus.publish(EventUpdated, UpdatedPayload.builder()
                    .sessionID(sessionID)
                    .todos(current)
                    .build());

            maybeScheduleSessionDeletion(sessionID, current);
            return UpdateResult.success();
        }
    }

    /** updateStatusById 的返回值 — 带错误信息 */
    public static class UpdateResult {
        private final boolean ok;
        private final String error;

        private UpdateResult(boolean ok, String error) {
            this.ok = ok;
            this.error = error;
        }

        public static UpdateResult success() { return new UpdateResult(true, null); }
        public static UpdateResult error(String msg) { return new UpdateResult(false, msg); }

        public boolean isOk() { return ok; }
        public String getError() { return error; }
    }

    // cluster: 单行 UPDATE todo 状态（按 id 定位）
    private static boolean writeTodoStatusToDb(String sessionID, String todoId, String status) {
        return writeTodoStatusToDb(sessionID, todoId, status, System.currentTimeMillis());
    }

    private static boolean writeTodoStatusToDb(String sessionID, String todoId, String status, long updatedAt) {
        try {
            if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.todoMapper == null) {
                // 测试或降级场景下允许仅以内存状态推进；生产集群应保证 mapper 可用
                log.warn("writeTodoStatusToDb skipped: todoMapper unavailable, sessionID={}, todoId={}", sessionID, todoId);
                return true;
            }
            int affected = MapperHolder.INSTANCE.todoMapper.updateStatusById(sessionID, todoId, status, updatedAt);
            if (affected <= 0) {
                log.warn("writeTodoStatusToDb no rows affected: sessionID={}, todoId={}, status={}", sessionID, todoId, status);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.error("writeTodoStatusToDb failed: {}", e.getMessage());
            return false;
        }
    }

    private static Object lockForSession(String sessionID) {
        if (sessionID == null || sessionID.isBlank()) return SessionTodo.class;
        return SESSION_LOCKS.computeIfAbsent(sessionID, __ -> new Object());
    }

    private static List<Info> normalizeSingleInProgress(String sessionID, List<Info> todos) {
        if (todos == null || todos.isEmpty()) return resolveTodos(todos);
        int firstIdx = -1;
        int demoted = 0;
        for (int i = 0; i < todos.size(); i++) {
            Info info = todos.get(i);
            if (info == null) continue;
            if (!"in_progress".equals(info.getStatus())) continue;
            if (firstIdx < 0) {
                firstIdx = i;
            } else {
                info.setStatus("pending");
                demoted++;
            }
        }
        if (demoted > 0) {
            log.warn("normalizeSingleInProgress: sessionID={}, demotedExtras={}", sessionID, demoted);
        }
        return todos;
    }

    /**
     * 顺序约束：在第一条未完成（pending/in_progress）之前可 completed；
     * 其后不得出现 completed/in_progress，违例条目降级为 pending。
     */
    static List<Info> normalizeSequentialProgress(String sessionID, List<Info> todos) {
        if (todos == null || todos.isEmpty()) return resolveTodos(todos);
        int firstIncompleteIdx = -1;
        for (int i = 0; i < todos.size(); i++) {
            Info info = todos.get(i);
            if (info == null) continue;
            if (!isTerminalDoneStatus(info.getStatus())) {
                firstIncompleteIdx = i;
                break;
            }
        }
        if (firstIncompleteIdx < 0) {
            return todos;
        }
        int demoted = 0;
        for (int i = firstIncompleteIdx + 1; i < todos.size(); i++) {
            Info info = todos.get(i);
            if (info == null) continue;
            String status = info.getStatus() != null ? info.getStatus().toLowerCase() : "pending";
            if ("completed".equals(status) || "complete".equals(status) || "done".equals(status)
                    || "in_progress".equals(status)) {
                log.warn("normalizeSequentialProgress: sessionID={}, demote out-of-order todoId={}, was={}",
                        sessionID, info.getId(), status);
                info.setStatus("pending");
                demoted++;
            }
        }
        if (demoted > 0) {
            log.warn("normalizeSequentialProgress: sessionID={}, demotedCount={}", sessionID, demoted);
        }
        return todos;
    }

    private static int indexOfTodo(List<Info> todos, String todoId) {
        for (int i = 0; i < todos.size(); i++) {
            Info info = todos.get(i);
            if (info != null && todoId.equals(info.getId())) {
                return i;
            }
        }
        return -1;
    }

    private static String validateSequentialComplete(List<Info> todos, int targetIdx, String todoId) {
        if (targetIdx < 0) {
            return "todoId not found in list";
        }
        for (int i = 0; i < targetIdx; i++) {
            Info before = todos.get(i);
            if (before != null && !isTerminalDoneStatus(before.getStatus())) {
                return "Cannot complete out of order: prior todo not finished (index=" + i + ")";
            }
        }
        for (Info info : todos) {
            if (info == null || todoId.equals(info.getId())) continue;
            if ("in_progress".equals(info.getStatus())) {
                return "Cannot complete todo while another is in_progress (id=" + info.getId() + ")";
            }
        }
        return null;
    }

    private static String validateSequentialInProgress(List<Info> todos, int targetIdx) {
        if (targetIdx < 0) {
            return "todoId not found in list";
        }
        for (int i = 0; i < targetIdx; i++) {
            Info before = todos.get(i);
            if (before != null && !isTerminalDoneStatus(before.getStatus())) {
                return "Cannot start todo out of order: prior todo not finished (index=" + i + ")";
            }
        }
        return null;
    }

    private static boolean isTerminalDoneStatus(String status) {
        if (status == null) return false;
        String s = status.toLowerCase();
        return "completed".equals(s) || "complete".equals(s) || "done".equals(s) || "cancelled".equals(s);
    }

    public static ConcurrentHashMap<String, List<Info>> getTodoStore() { return todoStore; }

    /**
     * 物理删除单条待办：内存 + 持久化 + Bus 事件。
     * 由 {@link TodoCleanupScheduler} 到期回调或外部显式调用。
     */
    public static void removeById(String sessionID, String todoId) {
        if (sessionID == null || sessionID.isBlank() || todoId == null || todoId.isBlank()) {
            return;
        }
        removeByIds(sessionID, List.of(todoId.trim()));
    }

    /** 按 id 批量物理删除待办，返回删除结果（单次 Bus 推送）。 */
    public static RemoveResult removeByIds(String sessionID, List<String> ids) {
        RemoveResult result = new RemoveResult();
        if (sessionID == null || sessionID.isBlank() || ids == null || ids.isEmpty()) {
            result.setRemaining(resolveTodos(get(sessionID)));
            return result;
        }
        synchronized (lockForSession(sessionID)) {
            List<Info> current = new ArrayList<>(get(sessionID));
            Set<String> requested = new HashSet<>();
            for (String id : ids) {
                if (id != null && !id.isBlank()) {
                    requested.add(id.trim());
                }
            }
            if (requested.isEmpty()) {
                result.setRemaining(current);
                return result;
            }

            Set<String> existingIds = new HashSet<>();
            for (Info info : current) {
                if (info != null && info.getId() != null && !info.getId().isBlank()) {
                    existingIds.add(info.getId());
                }
            }
            for (String id : requested) {
                if (!existingIds.contains(id)) {
                    result.getNotFoundIds().add(id);
                }
            }

            List<Info> updated = new ArrayList<>();
            for (Info info : current) {
                if (info == null || info.getId() == null) {
                    updated.add(info);
                    continue;
                }
                if (!requested.contains(info.getId())) {
                    updated.add(info);
                    continue;
                }
                if ("in_progress".equals(info.getStatus())) {
                    result.getBlockedInProgressIds().add(info.getId());
                    updated.add(info);
                    continue;
                }
                result.getDeletedIds().add(info.getId());
            }

            if (!result.getBlockedInProgressIds().isEmpty()) {
                result.setRemaining(current);
                return result;
            }
            if (result.getDeletedIds().isEmpty()) {
                result.setRemaining(current);
                return result;
            }

            todoStore.put(sessionID, updated);
            if (Storage.isDisk()) {
                Storage.write(new String[]{"todo", sessionID}, updated);
            } else {
                for (String deletedId : result.getDeletedIds()) {
                    deleteTodoRowFromDb(sessionID, deletedId);
                }
                if (Storage.shouldWriteSessionToDisk()) {
                    Storage.write(new String[]{"todo", sessionID}, updated);
                }
            }

            Bus.publish(EventUpdated, UpdatedPayload.builder()
                    .sessionID(sessionID)
                    .todos(updated)
                    .build());

            maybeScheduleSessionDeletion(sessionID, updated);
            result.setRemaining(updated);
            return result;
        }
    }

    /** {@link #removeByIds} 的删除结果 */
    public static class RemoveResult {
        private List<Info> remaining = List.of();
        private final List<String> deletedIds = new ArrayList<>();
        private final List<String> notFoundIds = new ArrayList<>();
        private final List<String> blockedInProgressIds = new ArrayList<>();

        public List<Info> getRemaining() { return remaining; }
        public void setRemaining(List<Info> remaining) { this.remaining = remaining != null ? remaining : List.of(); }
        public List<String> getDeletedIds() { return deletedIds; }
        public List<String> getNotFoundIds() { return notFoundIds; }
        public List<String> getBlockedInProgressIds() { return blockedInProgressIds; }
    }

    /** 列表非空且每条 status 均为 completed */
    static boolean isAllCompleted(List<Info> todos) {
        if (todos == null || todos.isEmpty()) {
            return false;
        }
        for (Info info : todos) {
            if (info == null || !"completed".equals(info.getStatus())) {
                return false;
            }
        }
        return true;
    }

    /**
     * 物理删除会话全部待办：内存 + 持久化 + Bus 推送空列表。
     * 由 {@link TodoCleanupScheduler} 到期回调或外部显式调用。
     */
    public static void removeAllForSession(String sessionID) {
        synchronized (lockForSession(sessionID)) {
            TodoCleanupScheduler.INSTANCE.cancelSession(sessionID);
            clearSessionTodos(sessionID, true);
        }
    }

    /**
     * 全部 completed 时按 max(updatedAt)+15s 调度会话级删除；否则取消倒计时。
     */
    static void maybeScheduleSessionDeletion(String sessionID, List<Info> todos) {
        if (sessionID == null || sessionID.isBlank()) {
            return;
        }
        List<Info> list = resolveTodos(todos);
        if (!isAllCompleted(list)) {
            TodoCleanupScheduler.INSTANCE.cancelSession(sessionID);
            return;
        }
        long now = System.currentTimeMillis();
        long maxUpdatedAt = maxUpdatedAt(list, now);
        long deleteAt = maxUpdatedAt + TodoCleanupScheduler.COMPLETED_DELETE_DELAY_MS;
        TodoCleanupScheduler.INSTANCE.scheduleSessionDeletion(sessionID, Math.max(0L, deleteAt - now));
    }

    /**
     * 加载/读取时：非全 completed 不删；全 completed 且已过期则静默清空，否则重调度剩余时间。
     * 静默持久化，不发布 Bus 事件。
     */
    private static List<Info> reconcileCompletedDeletion(String sessionID, List<Info> todos) {
        if (todos == null || todos.isEmpty()) {
            TodoCleanupScheduler.INSTANCE.cancelSession(sessionID);
            return resolveTodos(todos);
        }

        if (!isAllCompleted(todos)) {
            TodoCleanupScheduler.INSTANCE.cancelSession(sessionID);
            return todos;
        }

        long now = System.currentTimeMillis();
        boolean patched = false;
        for (Info info : todos) {
            if (info == null) continue;
            if (info.getUpdatedAt() == null) {
                info.setUpdatedAt(now);
                patched = true;
            }
        }

        long maxUpdatedAt = maxUpdatedAt(todos, now);
        long deleteAt = maxUpdatedAt + TodoCleanupScheduler.COMPLETED_DELETE_DELAY_MS;
        if (deleteAt <= now) {
            TodoCleanupScheduler.INSTANCE.cancelSession(sessionID);
            clearSessionTodos(sessionID, false);
            return List.of();
        }

        TodoCleanupScheduler.INSTANCE.scheduleSessionDeletion(sessionID, deleteAt - now);
        if (patched) {
            todoStore.put(sessionID, todos);
            persistSessionTodosWithoutEvent(sessionID, todos);
        }
        return todos;
    }

    private static long maxUpdatedAt(List<Info> todos, long fallback) {
        long max = 0L;
        for (Info info : todos) {
            if (info == null) continue;
            Long updatedAt = info.getUpdatedAt();
            if (updatedAt != null && updatedAt > max) {
                max = updatedAt;
            }
        }
        return max > 0L ? max : fallback;
    }

    private static void clearSessionTodos(String sessionID, boolean publishEvent) {
        todoStore.put(sessionID, List.of());
        persistSessionTodosWithoutEvent(sessionID, List.of());
        if (publishEvent) {
            Bus.publish(EventUpdated, UpdatedPayload.builder()
                    .sessionID(sessionID)
                    .todos(List.of())
                    .build());
        }
    }

    private static void persistSessionTodosWithoutEvent(String sessionID, List<Info> todos) {
        if (Storage.isDisk()) {
            Storage.write(new String[]{"todo", sessionID}, todos);
            return;
        }

        try {
            if (MapperHolder.INSTANCE != null && MapperHolder.INSTANCE.todoMapper != null) {
                MapperHolder.INSTANCE.todoMapper.deleteBySession(sessionID);
            }
        } catch (Exception e) {
            log.error("persistSessionTodosWithoutEvent deleteBySession failed: sessionID={}, err={}",
                    sessionID, e.getMessage());
        }
        if (Storage.shouldWriteSessionToDisk()) {
            Storage.write(new String[]{"todo", sessionID}, todos);
        }
    }

    private static void deleteTodoFromPersistence(String sessionID, String todoId, List<Info> remaining) {
        if (Storage.isDisk()) {
            Storage.write(new String[]{"todo", sessionID}, remaining);
            return;
        }

        deleteTodoRowFromDb(sessionID, todoId);
        if (Storage.shouldWriteSessionToDisk()) {
            Storage.write(new String[]{"todo", sessionID}, remaining);
        }
    }

    private static void deleteTodoRowFromDb(String sessionID, String todoId) {
        try {
            if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.todoMapper == null) {
                return;
            }
            MapperHolder.INSTANCE.todoMapper.deleteById(sessionID, todoId);
        } catch (Exception e) {
            log.error("deleteTodoRowFromDb failed: sessionID={}, todoId={}, err={}", sessionID, todoId, e.getMessage());
        }
    }

    private static Long parseUpdatedAt(Object raw) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(raw));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 将会话中 plan 来源待办提升为 skill 来源。
     *
     * 用于非 plan -> plan -> plan_exit 自动回切后触发自动执行。
     * 返回转换数量。
     */
    public static int promotePlanTodosToSkill(String sessionID) {
        List<Info> current = get(sessionID);
        if (current == null || current.isEmpty()) return 0;
        int changed = 0;
        for (Info info : current) {
            if (info == null) continue;
            if ("plan".equalsIgnoreCase(info.getSource())) {
                info.setSource("skill");
                changed++;
            }
        }
        if (changed > 0) {
            update(sessionID, current);
        }
        return changed;
    }
}