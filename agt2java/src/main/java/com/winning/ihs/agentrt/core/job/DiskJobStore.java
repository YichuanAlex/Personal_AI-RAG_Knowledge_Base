package com.winning.ihs.agentrt.core.job;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.job.definition.JobKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Disk (JSON 文件) 存储实现 — 使用 {@link Storage} 进行 JobDef 和 JobTodo 持久化。
 *
 * <p>存储 key 模式：
 * <ul>
 *   <li>JobDef：["jobdef", scope, jobKey] — 按 scope 分目录</li>
 *   <li>JobTodo：["jobtodo", todoId] — 全量存储</li>
 * </ul></p>
 *
 * <p>JobLog 不在此 Store 管理 — Disk 模式下由 FileJobLogStore 写文件日志。</p>
 */
public class DiskJobStore {

    private static final Logger log = LoggerFactory.getLogger(DiskJobStore.class);

    // ==================== JobDef ====================

    /** Upsert JobDef — 相同 jobKey 时覆盖 */
    public void upsertDef(JobDef def) {
        if (def == null || def.getJobKey() == null) return;
        JobKey jk = JobKey.parse(def.getJobKey());
        Storage.write(defKey(jk.getScope(), def.getJobKey()), def);
        log.debug("DiskJobStore upsertDef: jobKey={}", def.getJobKey());
    }

    /** 按 jobKey 查单个 JobDef */
    public JobDef getDefByKey(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) return null;
        JobKey jk = JobKey.parse(jobKey);
        try {
            return Storage.read(defKey(jk.getScope(), jobKey), JobDef.class);
        } catch (Storage.NotFoundError e) {
            return null;
        }
    }

    /** 列出指定 scope 下的 JobDef */
    public List<JobDef> listDefsByScope(String scope) {
        if (scope == null || scope.isBlank()) return listDefsAll();
        List<String[]> keys = Storage.list(new String[]{"jobdef", scope});
        return deserializeDefs(keys);
    }

    /** 列出所有 JobDef */
    public List<JobDef> listDefsAll() {
        List<String[]> keys = Storage.list(new String[]{"jobdef"});
        return deserializeDefs(keys);
    }

    /** 列出到期 JobDef — enabled=1 且 nextFireAt <= beforeMs */
    public List<JobDef> listDue(long beforeMs, int limit) {
        List<JobDef> all = listDefsAll();
        return all.stream()
            .filter(d -> d.getEnabled() == 1)
            .filter(d -> d.getNextFireAt() > 0 && d.getNextFireAt() <= beforeMs)
            .limit(limit)
            .toList();
    }

    /** 更新 nextFireAt */
    public void updateNextFire(String jobKey, long nextFireAt) {
        JobDef def = getDefByKey(jobKey);
        if (def == null) return;
        def.setNextFireAt(nextFireAt);
        JobKey jk = JobKey.parse(jobKey);
        Storage.write(defKey(jk.getScope(), jobKey), def);
    }

    /** 启用/禁用 JobDef */
    public void enableDef(String jobKey, boolean enabled) {
        JobDef def = getDefByKey(jobKey);
        if (def == null) return;
        def.setEnabled(enabled ? 1 : 0);
        JobKey jk = JobKey.parse(jobKey);
        Storage.write(defKey(jk.getScope(), jobKey), def);
    }

    /** 删除 JobDef 及其所有 Todo（不限状态） */
    public boolean removeDef(String jobKey) {
        if (jobKey == null) return false;
        JobDef def = getDefByKey(jobKey);
        if (def == null) return false;
        JobKey jk = JobKey.parse(jobKey);
        Storage.remove(defKey(jk.getScope(), jobKey));
        // 清理该 Job 的所有 Todo（包括 completed/failed/killed/timeout）
        List<JobTodo> allTodos = listTodosByJobKey(jobKey);
        for (JobTodo t : allTodos) {
            Storage.remove(todoKey(t.getId()));
        }
        log.info("DiskJobStore removeDef: jobKey={}, removed {} todos (all statuses)", jobKey, allTodos.size());
        return true;
    }

    // ==================== JobTodo ====================

    /** 插入 Todo */
    public void insertTodo(JobTodo todo) {
        if (todo == null || todo.getId() == null) return;
        Storage.write(todoKey(todo.getId()), todo);
        log.debug("DiskJobStore insertTodo: id={} jobKey={}", todo.getId(), todo.getJobKey());
    }

    /** 按 ID 查单个 Todo */
    public JobTodo getTodoById(String id) {
        if (id == null || id.isBlank()) return null;
        try {
            return Storage.read(todoKey(id), JobTodo.class);
        } catch (Storage.NotFoundError e) {
            return null;
        }
    }

    /** 认领 Todo — 改状态为 running */
    public boolean claimTodo(String id, String executorId, long claimedAt, long startedAt) {
        JobTodo todo = getTodoById(id);
        if (todo == null) return false;
        if (!"pending".equals(todo.getStatus())) return false;
        todo.setStatus("running");
        todo.setExecutorId(executorId);
        todo.setClaimedAt(claimedAt);
        todo.setStartedAt(startedAt);
        Storage.write(todoKey(id), todo);
        log.debug("DiskJobStore claimTodo: id={} executor={}", id, executorId);
        return true;
    }

    /** 更新终态 */
    public void updateTerminal(String id, String status, long finishedAt, long durationMs,
                                String resultSummary, String errorMessage) {
        JobTodo todo = getTodoById(id);
        if (todo == null) return;
        todo.setStatus(status);
        todo.setFinishedAt(finishedAt);
        todo.setDurationMs(durationMs);
        todo.setResultSummary(resultSummary);
        todo.setErrorMessage(errorMessage);
        Storage.write(todoKey(id), todo);
    }

    /** 仅改状态 */
    public void updateTodoStatus(String id, String status) {
        JobTodo todo = getTodoById(id);
        if (todo == null) return;
        todo.setStatus(status);
        Storage.write(todoKey(id), todo);
    }

    /** 重置为 pending（用于重试） */
    public void rescheduleForRetry(String id, long fireAt, int attempt, String errorMessage) {
        JobTodo todo = getTodoById(id);
        if (todo == null) return;
        todo.setStatus("pending");
        todo.setFireAt(fireAt);
        todo.setAttempt(attempt);
        todo.setErrorMessage(errorMessage);
        todo.setExecutorId(null);
        todo.setClaimedAt(null);
        todo.setStartedAt(null);
        todo.setFinishedAt(null);
        todo.setDurationMs(null);
        Storage.write(todoKey(id), todo);
    }

    /** 查 running Todo */
    public List<JobTodo> listRunningTodos() {
        return scanAllTodos().stream()
            .filter(t -> "running".equals(t.getStatus()))
            .toList();
    }

    /** 查指定 Job 的 pending Todo */
    public List<JobTodo> listPendingByJobKey(String jobKey) {
        return scanAllTodos().stream()
            .filter(t -> jobKey.equals(t.getJobKey()) && "pending".equals(t.getStatus()))
            .toList();
    }

    /** 查指定 Job 的所有 Todo */
    public List<JobTodo> listTodosByJobKey(String jobKey) {
        return scanAllTodos().stream()
            .filter(t -> jobKey.equals(t.getJobKey()))
            .toList();
    }

    /** 计算 pending + running 数量 */
    public int countActiveByJobKey(String jobKey) {
        return (int) scanAllTodos().stream()
            .filter(t -> jobKey.equals(t.getJobKey())
                && ("pending".equals(t.getStatus()) || "running".equals(t.getStatus())))
            .count();
    }

    /** 列出可认领的 pending Todo（fire_at <= nowMs） */
    public List<JobTodo> listClaimable(long nowMs, int limit) {
        return scanAllTodos().stream()
            .filter(t -> "pending".equals(t.getStatus()))
            .filter(t -> t.getFireAt() <= nowMs)
            .sorted(Comparator.comparingLong(JobTodo::getFireAt))
            .limit(limit)
            .toList();
    }

    /** 删除 Todo */
    public boolean deleteTodo(String id) {
        if (id == null) return false;
        JobTodo todo = getTodoById(id);
        if (todo == null) return false;
        Storage.remove(todoKey(id));
        return true;
    }

    /** 列出所有终态 Todo（completed/failed/killed/timeout） */
    public List<JobTodo> listTerminalTodos() {
        return scanAllTodos().stream()
            .filter(t -> isTerminal(t.getStatus()))
            .toList();
    }

    private static boolean isTerminal(String status) {
        return "completed".equals(status) || "failed".equals(status)
            || "killed".equals(status) || "timeout".equals(status);
    }

    // ==================== 内部方法 ====================

    /** JobDef 存储 key: ["jobdef", scope, jobKey] */
    private static String[] defKey(String scope, String jobKey) {
        return new String[]{"jobdef", scope != null ? scope : "global", jobKey};
    }

    /** JobTodo 存储 key: ["jobtodo", todoId] */
    private static String[] todoKey(String todoId) {
        return new String[]{"jobtodo", todoId};
    }

    /** 扫描并反序列化 JobDef 列表 */
    private List<JobDef> deserializeDefs(List<String[]> keys) {
        List<JobDef> result = new ArrayList<>();
        for (String[] k : keys) {
            try {
                result.add(Storage.read(k, JobDef.class));
            } catch (Storage.NotFoundError e) {
                // 文件已被删除，跳过
            } catch (Exception e) {
                log.warn("Failed to read JobDef key={}: {}", String.join("/", k), e.getMessage());
            }
        }
        return result;
    }

    /** 全量扫描所有 Todo */
    private List<JobTodo> scanAllTodos() {
        List<String[]> keys = Storage.list(new String[]{"jobtodo"});
        List<JobTodo> result = new ArrayList<>();
        for (String[] k : keys) {
            try {
                result.add(Storage.read(k, JobTodo.class));
            } catch (Storage.NotFoundError e) {
                // 文件已被删除，跳过
            } catch (Exception e) {
                log.warn("Failed to read JobTodo key={}: {}", String.join("/", k), e.getMessage());
            }
        }
        return result;
    }
}
