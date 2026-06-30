package com.winning.ihs.agentrt.core.job;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.Base64;

/**
 * Disk (JSON 文件) 存储实现 — 使用 {@link Storage} 进行 JobDef 和 JobTodo 持久化。
 *
 * <p>存储 key 模式（位于 {@code agentrt.root-dir} 下 {@code job/} 目录）：
 * <ul>
 *   <li>JobDef：["job", "jobdef", "by-key", base64url(jobKey)] — scope 仅存 JSON 字段，避免 macOS 将 {@code :} 展开成多层目录</li>
 *   <li>JobTodo：["job", "jobtodo", todoId] — 全量存储</li>
 * </ul></p>
 *
 * <p>兼容旧版根目录直写 {@code jobdef/}、{@code jobtodo/}；读取时自动迁移到新路径。</p>
 *
 * <p>JobLog 不在此 Store 管理 — Disk 模式下由 FileJobLogStore 写文件日志。</p>
 */
public class DiskJobStore {

    private static final Logger log = LoggerFactory.getLogger(DiskJobStore.class);

    static final String JOB_ROOT = "job";
    static final String JOBDEF_DIR = "jobdef";
    static final String JOBTODO_DIR = "jobtodo";

    // ==================== JobDef ====================

    /** Upsert JobDef — 相同 jobKey 时覆盖 */
    public void upsertDef(JobDef def) {
        if (def == null || def.getJobKey() == null) return;
        Storage.write(defKeyByJobKey(def.getJobKey()), def);
        removeLegacyDefFiles(def.getJobKey());
        log.debug("DiskJobStore upsertDef: jobKey={}", def.getJobKey());
    }

    /** 按 jobKey 查单个 JobDef */
    public JobDef getDefByKey(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) return null;
        JobDef def = readDef(defKeyByJobKey(jobKey));
        if (def != null) return def;
        def = readDef(legacyDefKeyByJobKey(jobKey));
        if (def != null) {
            upsertDef(def);
            return def;
        }
        return findDefByJobKeyScan(jobKey);
    }

    /** 列出指定 scope 下的 JobDef（按 JobDef.scope 字段过滤，兼容历史错误目录） */
    public List<JobDef> listDefsByScope(String scope) {
        if (scope == null || scope.isBlank()) return listDefsAll();
        return listDefsAll().stream()
                .filter(d -> scope.equals(d.getScope()))
                .toList();
    }

    /** 列出所有 JobDef（同 jobKey 优先 canonical by-key 路径） */
    public List<JobDef> listDefsAll() {
        LinkedHashMap<String, JobDef> canonical = new LinkedHashMap<>();
        LinkedHashMap<String, JobDef> legacy = new LinkedHashMap<>();
        for (String[] k : listAllDefKeys()) {
            JobDef def = readDef(k);
            if (def == null || def.getJobKey() == null) continue;
            if (isCanonicalDefKey(k)) {
                canonical.put(def.getJobKey(), def);
            } else {
                legacy.putIfAbsent(def.getJobKey(), def);
            }
        }
        for (Map.Entry<String, JobDef> entry : legacy.entrySet()) {
            canonical.putIfAbsent(entry.getKey(), entry.getValue());
        }
        return new ArrayList<>(canonical.values());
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
        upsertDef(def);
    }

    /** 启用/禁用 JobDef */
    public void enableDef(String jobKey, boolean enabled) {
        JobDef def = getDefByKey(jobKey);
        if (def == null) return;
        def.setEnabled(enabled ? 1 : 0);
        upsertDef(def);
    }

    /** 删除 JobDef 及其所有 Todo（不限状态） */
    public boolean removeDef(String jobKey) {
        if (jobKey == null) return false;
        JobDef def = getDefByKey(jobKey);
        if (def == null) return false;
        try {
            Storage.remove(defKeyByJobKey(jobKey));
        } catch (Exception ignored) {}
        try {
            Storage.remove(legacyDefKeyByJobKey(jobKey));
        } catch (Exception ignored) {}
        removeLegacyDefFiles(jobKey);
        // 清理该 Job 的所有 Todo（包括 completed/failed/killed/timeout）
        List<JobTodo> allTodos = listTodosByJobKey(jobKey);
        for (JobTodo t : allTodos) {
            removeTodoFiles(t.getId());
        }
        log.info("DiskJobStore removeDef: jobKey={}, removed {} todos (all statuses)", jobKey, allTodos.size());
        return true;
    }

    // ==================== JobTodo ====================

    /** 插入 Todo */
    public void insertTodo(JobTodo todo) {
        if (todo == null || todo.getId() == null) return;
        Storage.write(todoKey(todo.getId()), todo);
        removeLegacyTodoFile(todo.getId());
        log.debug("DiskJobStore insertTodo: id={} jobKey={}", todo.getId(), todo.getJobKey());
    }

    /** 按 ID 查单个 Todo */
    public JobTodo getTodoById(String id) {
        if (id == null || id.isBlank()) return null;
        JobTodo todo = readTodo(todoKey(id));
        if (todo != null) return todo;
        todo = readTodo(legacyTodoKey(id));
        if (todo != null) {
            insertTodo(todo);
        }
        return todo;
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
        removeLegacyTodoFile(id);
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
        removeLegacyTodoFile(id);
    }

    /** 仅改状态 */
    public void updateTodoStatus(String id, String status) {
        JobTodo todo = getTodoById(id);
        if (todo == null) return;
        todo.setStatus(status);
        Storage.write(todoKey(id), todo);
        removeLegacyTodoFile(id);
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
        removeLegacyTodoFile(id);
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
        removeTodoFiles(id);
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

    /** JobDef 存储 key: ["job", "jobdef", "by-key", base64url(jobKey)] */
    static String[] defKeyByJobKey(String jobKey) {
        return new String[]{JOB_ROOT, JOBDEF_DIR, "by-key", encodePathSegment(jobKey)};
    }

    /** 旧版 JobDef key: ["jobdef", "by-key", base64url(jobKey)] */
    static String[] legacyDefKeyByJobKey(String jobKey) {
        return new String[]{JOBDEF_DIR, "by-key", encodePathSegment(jobKey)};
    }

    static boolean isCanonicalDefKey(String[] key) {
        if (key.length == 4 && JOB_ROOT.equals(key[0]) && JOBDEF_DIR.equals(key[1]) && "by-key".equals(key[2])) {
            return true;
        }
        return key.length == 3 && JOBDEF_DIR.equals(key[0]) && "by-key".equals(key[1]);
    }

    /** macOS 会把路径中的 {@code :} 展开成多级目录，故 scope/jobKey 必须编码后再作路径段 */
    static String encodePathSegment(String raw) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private JobDef readDef(String[] key) {
        try {
            return Storage.read(key, JobDef.class);
        } catch (Storage.NotFoundError e) {
            return null;
        } catch (Exception e) {
            log.warn("Failed to read JobDef key={}: {}", String.join("/", key), e.getMessage());
            return null;
        }
    }

    private JobTodo readTodo(String[] key) {
        try {
            return Storage.read(key, JobTodo.class);
        } catch (Storage.NotFoundError e) {
            return null;
        } catch (Exception e) {
            log.warn("Failed to read JobTodo key={}: {}", String.join("/", key), e.getMessage());
            return null;
        }
    }

    private List<String[]> listAllDefKeys() {
        List<String[]> result = new ArrayList<>();
        result.addAll(Storage.list(new String[]{JOB_ROOT, JOBDEF_DIR}));
        result.addAll(Storage.list(new String[]{JOBDEF_DIR}));
        return result;
    }

    private void removeLegacyDefFiles(String jobKey) {
        try {
            Storage.remove(legacyDefKeyByJobKey(jobKey));
        } catch (Exception ignored) {}
        for (String[] k : Storage.list(new String[]{JOBDEF_DIR})) {
            if (isCanonicalDefKey(k)) continue;
            JobDef def = readDef(k);
            if (def != null && jobKey.equals(def.getJobKey())) {
                Storage.remove(k);
            }
        }
    }

    /** JobTodo 存储 key: ["job", "jobtodo", todoId] */
    static String[] todoKey(String todoId) {
        return new String[]{JOB_ROOT, JOBTODO_DIR, todoId};
    }

    /** 旧版 JobTodo key: ["jobtodo", todoId] */
    static String[] legacyTodoKey(String todoId) {
        return new String[]{JOBTODO_DIR, todoId};
    }

    /** 全量扫描所有 Todo（新路径优先，按 id 去重） */
    private List<JobTodo> scanAllTodos() {
        LinkedHashMap<String, JobTodo> byId = new LinkedHashMap<>();
        for (String[] k : listAllTodoKeys()) {
            JobTodo todo = readTodo(k);
            if (todo == null || todo.getId() == null) continue;
            boolean canonical = isCanonicalTodoKey(k);
            if (canonical || !byId.containsKey(todo.getId())) {
                byId.put(todo.getId(), todo);
            }
        }
        return new ArrayList<>(byId.values());
    }

    private List<String[]> listAllTodoKeys() {
        List<String[]> result = new ArrayList<>();
        result.addAll(Storage.list(new String[]{JOB_ROOT, JOBTODO_DIR}));
        result.addAll(Storage.list(new String[]{JOBTODO_DIR}));
        return result;
    }

    private static boolean isCanonicalTodoKey(String[] key) {
        return key.length == 3 && JOB_ROOT.equals(key[0]) && JOBTODO_DIR.equals(key[1]);
    }

    private void removeLegacyTodoFile(String todoId) {
        try {
            Storage.remove(legacyTodoKey(todoId));
        } catch (Exception ignored) {}
    }

    private void removeTodoFiles(String todoId) {
        try {
            Storage.remove(todoKey(todoId));
        } catch (Exception ignored) {}
        removeLegacyTodoFile(todoId);
    }

    /** 按 jobKey 扫描（兼容旧版 scope/jobKey 直写路径） */
    private JobDef findDefByJobKeyScan(String jobKey) {
        JobDef canonical = null;
        JobDef legacy = null;
        for (String[] k : listAllDefKeys()) {
            JobDef def = readDef(k);
            if (def == null || !jobKey.equals(def.getJobKey())) continue;
            if (isCanonicalDefKey(k)) {
                canonical = def;
            } else if (legacy == null) {
                legacy = def;
            }
        }
        JobDef found = canonical != null ? canonical : legacy;
        if (found != null) {
            upsertDef(found);
        }
        return found;
    }
}
