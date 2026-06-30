package com.winning.ihs.agentrt.base.api;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.job.DiskJobStore;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.job.schedule.JobNextFireSupport;
import com.winning.ihs.agentrt.tools.job.JobDialogOperations;
import com.winning.ihs.agentrt.tools.job.JobToolSupport;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/**
 * JobApi Disk 模式实现 — 委托 {@link DiskJobStore}（JSON 文件存储）。
 *
 * <p>仅在 Disk 模式（无 agentrtDataSource bean）时生效，与 JobApiImpl 互斥。</p>
 *
 * <p>Disk 模式下 JobDef 和 JobTodo 以 JSON 文件存储在 Storage 根目录 {@code job/} 下，
 * 进程重启后 pending Todo 可从文件恢复继续执行。</p>
 */
@Component
@ConditionalOnMissingBean(name = "agentrtDataSource")
public class DiskJobApiImpl implements JobApi {

    private static final Logger log = LoggerFactory.getLogger(DiskJobApiImpl.class);

    /** 全局静态实例 — Spring 初始化后可用 */
    public static volatile DiskJobApiImpl INSTANCE;

    private final DiskJobStore store;

    public DiskJobApiImpl() {
        // 不在 DB 模式下初始化（双重保险）
        this.store = Storage.isDisk() ? new DiskJobStore() : null;
        INSTANCE = this;
        JobApiHolder.INSTANCE = this;
    }

    /** 检查 DiskJobStore 是否可用 */
    private boolean storeAvailable() {
        if (store == null) {
            log.warn("DiskJobStore not initialized — job operations unavailable");
            return false;
        }
        return true;
    }

    // ── 查询 JobDef ──

    @Override
    public List<JobDef> listDefs(String scope) {
        if (!storeAvailable()) return List.of();
        if (scope != null && !scope.isBlank()) {
            return store.listDefsByScope(scope);
        }
        return store.listDefsAll();
    }

    @Override
    public JobDef getByKey(String jobKey) {
        if (!storeAvailable()) return null;
        return store.getDefByKey(jobKey);
    }

    // ── 查询 Todo ──

    @Override
    public JobTodo getTodoById(String todoId) {
        if (!storeAvailable()) return null;
        return store.getTodoById(todoId);
    }

    @Override
    public List<JobTodo> listTodosByJobKey(String jobKey) {
        if (!storeAvailable()) return List.of();
        return store.listPendingByJobKey(jobKey);
    }

    @Override
    public List<JobTodo> listAllTodosByJobKey(String jobKey) {
        if (!storeAvailable()) return List.of();
        return store.listTodosByJobKey(jobKey);
    }

    @Override
    public List<JobTodo> listRunningTodos() {
        if (!storeAvailable()) return List.of();
        return store.listRunningTodos();
    }

    // ── 触发 ──

    @Override
    public String trigger(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) throw new IllegalArgumentException("jobKey is required");
        if (!storeAvailable()) throw new IllegalStateException("DiskJobStore not initialized");

        JobDef def = store.getDefByKey(jobKey);
        if (def == null) throw new IllegalArgumentException("JobDef not found: " + jobKey);
        if (def.getEnabled() != 1) throw new IllegalArgumentException("JobDef disabled: " + jobKey);

        JobTodo todo = new JobTodo();
        todo.setId("job_" + UUID.randomUUID().toString().replace("-", "").substring(0, 26));
        todo.setJobKey(jobKey);
        todo.setFireAt(System.currentTimeMillis());
        todo.setStatus("pending");
        todo.setTriggerMode("manual");
        todo.setAttempt(1);
        todo.setShardIndex(0);
        todo.setShardTotal(1);
        todo.setParamsSnapshot(def.getParamsJson());
        todo.setCreatedAt(System.currentTimeMillis());
        store.insertTodo(todo);

        log.info("Job triggered (disk): jobKey={} todoId={} triggerMode=manual", jobKey, todo.getId());
        return todo.getId();
    }

    // ── 中止 ──

    @Override
    public boolean killTodo(String todoId) {
        if (todoId == null || todoId.isBlank()) return false;
        if (!storeAvailable()) return false;

        JobTodo todo = store.getTodoById(todoId);
        if (todo == null) return false;
        if (!"running".equals(todo.getStatus())) return false;

        store.updateTodoStatus(todoId, "killed");
        log.info("Todo killed (disk): id={}", todoId);
        return true;
    }

    // ── JobDef 管理 ──

    @Override
    public JobDef registerDef(JobDef def) {
        if (def == null || def.getJobKey() == null) throw new IllegalArgumentException("def and jobKey are required");
        if (!storeAvailable()) throw new IllegalStateException("DiskJobStore not initialized");

        // 首次注册时填充默认值
        if (def.getCreatedAt() == 0) def.setCreatedAt(System.currentTimeMillis());
        if (def.getUpdatedAt() == 0) def.setUpdatedAt(System.currentTimeMillis());
        if (def.getEnabled() == 0) def.setEnabled(1);
        store.upsertDef(def);
        log.info("JobDef registered (disk): jobKey={}", def.getJobKey());
        return def;
    }

    @Override
    public boolean removeDef(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) return false;
        if (!storeAvailable()) return false;
        boolean removed = store.removeDef(jobKey);
        if (removed) log.info("JobDef removed (disk): jobKey={}", jobKey);
        return removed;
    }

    @Override
    public boolean enableDef(String jobKey, boolean enabled) {
        if (jobKey == null || jobKey.isBlank()) return false;
        if (!storeAvailable()) return false;
        JobDef def = store.getDefByKey(jobKey);
        if (def == null) return false;
        store.enableDef(jobKey, enabled);
        log.info("JobDef {} (disk): jobKey={}", enabled ? "enabled" : "disabled", jobKey);
        return true;
    }

    @Override
    public List<JobDef> listDialogDefs(String workspaceDirectory) {
        if (!storeAvailable() || workspaceDirectory == null || workspaceDirectory.isBlank()) {
            return List.of();
        }
        LinkedHashMap<String, JobDef> merged = new LinkedHashMap<>();
        for (String scope : JobToolSupport.visibleJobScopes(workspaceDirectory)) {
            for (JobDef def : store.listDefsByScope(scope)) {
                if (JobDialogOperations.isDialog(def)) {
                    merged.put(def.getJobKey(), def);
                }
            }
        }
        return new ArrayList<>(merged.values());
    }

    @Override
    public JobDef upsertDialogSchedule(DialogJobSpec spec) {
        if (!storeAvailable()) throw new IllegalStateException("DiskJobStore not initialized");
        JobDef def = JobDialogOperations.buildDialogDef(spec,
                agent -> JobToolSupport.jobScopeForAgent(agent, spec.getWorkspaceDirectory()));
        JobDef existing = store.getDefByKey(def.getJobKey());
        long now = System.currentTimeMillis();
        if (existing != null) {
            def.setCreatedAt(existing.getCreatedAt());
            def.setVersion(existing.getVersion() + 1);
            if (JobNextFireSupport.shouldPreserveNextFire(existing, def, now)) {
                def.setNextFireAt(existing.getNextFireAt());
            }
            JobDialogOperations.preserveExecutionHistory(def, existing);
        } else {
            def.setCreatedAt(now);
            def.setVersion(1);
        }
        def.setUpdatedAt(now);
        store.upsertDef(def);
        log.info("Dialog job upserted (disk): jobKey={}", def.getJobKey());
        return def;
    }

    /** 获取 DiskJobStore — 供 StandaloneJobCoordinator 使用 */
    public DiskJobStore getStore() {
        return store;
    }
}
