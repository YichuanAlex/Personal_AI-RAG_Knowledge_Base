package com.winning.ihs.agentrt.base.api;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.job.schedule.JobNextFireSupport;
import com.winning.ihs.agentrt.tools.job.JobDialogOperations;
import com.winning.ihs.agentrt.tools.job.JobToolSupport;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/**
 * JobApi DB 模式实现 — 委托 MyBatis Mapper（JobDefMapper + JobTodoMapper）。
 *
 * <p>仅在 DB 模式（有 agentrtDataSource bean）时生效，与 DiskJobApiImpl 互斥。</p>
 */
@Component
@ConditionalOnBean(name = "agentrtDataSource")
public class JobApiImpl implements JobApi {

    private static final Logger log = LoggerFactory.getLogger(JobApiImpl.class);

    /** 全局静态实例 — Spring 初始化后可用 */
    public static volatile JobApiImpl INSTANCE;

    public JobApiImpl() {
        INSTANCE = this;
        JobApiHolder.INSTANCE = this;
    }

    // ── 查询 JobDef ──

    @Override
    public List<JobDef> listDefs(String scope) {
        if (scope == null || scope.isBlank()) {
            return List.of();
        }
        return MapperHolder.INSTANCE.jobDefMapper.listByScope(scope, 500);
    }

    @Override
    public JobDef getByKey(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) return null;
        return MapperHolder.INSTANCE.jobDefMapper.getByKey(jobKey);
    }

    // ── 查询 Todo ──

    @Override
    public JobTodo getTodoById(String todoId) {
        if (todoId == null || todoId.isBlank()) return null;
        return MapperHolder.INSTANCE.jobTodoMapper.getById(todoId);
    }

    @Override
    public List<JobTodo> listTodosByJobKey(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) return List.of();
        return MapperHolder.INSTANCE.jobTodoMapper.listPendingByJobKey(jobKey);
    }

    @Override
    public List<JobTodo> listAllTodosByJobKey(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) return List.of();
        return MapperHolder.INSTANCE.jobTodoMapper.listByJobKey(jobKey, 200);
    }

    @Override
    public List<JobTodo> listRunningTodos() {
        return MapperHolder.INSTANCE.jobTodoMapper.listRunning();
    }

    // ── 触发 ──

    @Override
    public String trigger(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) throw new IllegalArgumentException("jobKey is required");
        JobDef def = MapperHolder.INSTANCE.jobDefMapper.getByKey(jobKey);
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
        MapperHolder.INSTANCE.jobTodoMapper.insert(todo);

        log.info("Job triggered: jobKey={} todoId={} triggerMode=manual", jobKey, todo.getId());
        return todo.getId();
    }

    // ── 中止 ──

    @Override
    public boolean killTodo(String todoId) {
        if (todoId == null || todoId.isBlank()) return false;
        JobTodo todo = MapperHolder.INSTANCE.jobTodoMapper.getById(todoId);
        if (todo == null) return false;
        if (!"running".equals(todo.getStatus())) return false;

        MapperHolder.INSTANCE.jobTodoMapper.updateStatus(todoId, "killed");
        log.info("Todo killed: id={}", todoId);
        return true;
    }

    // ── JobDef 管理 ──

    @Override
    public JobDef registerDef(JobDef def) {
        if (def == null || def.getJobKey() == null) throw new IllegalArgumentException("def and jobKey are required");
        MapperHolder.INSTANCE.jobDefMapper.upsert(def);
        log.info("JobDef registered: jobKey={}", def.getJobKey());
        return def;
    }

    @Override
    public boolean removeDef(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) return false;
        MapperHolder.INSTANCE.jobTodoMapper.deleteByJobKey(jobKey);
        int deleted = MapperHolder.INSTANCE.jobDefMapper.deleteByKey(jobKey);
        if (deleted > 0) log.info("JobDef removed: jobKey={}", jobKey);
        return deleted > 0;
    }

    @Override
    public boolean enableDef(String jobKey, boolean enabled) {
        if (jobKey == null || jobKey.isBlank()) return false;
        JobDef def = MapperHolder.INSTANCE.jobDefMapper.getByKey(jobKey);
        if (def == null) return false;
        MapperHolder.INSTANCE.jobDefMapper.updateEnabled(jobKey, enabled ? 1 : 0, System.currentTimeMillis());
        log.info("JobDef {}: jobKey={}", enabled ? "enabled" : "disabled", jobKey);
        return true;
    }

    @Override
    public List<JobDef> listDialogDefs(String workspaceDirectory) {
        if (workspaceDirectory == null || workspaceDirectory.isBlank()) return List.of();
        LinkedHashMap<String, JobDef> merged = new LinkedHashMap<>();
        for (String scope : JobToolSupport.visibleJobScopes(workspaceDirectory)) {
            for (JobDef def : MapperHolder.INSTANCE.jobDefMapper.listByScope(scope, 500)) {
                if (JobDialogOperations.isDialog(def)) {
                    merged.put(def.getJobKey(), def);
                }
            }
        }
        return new ArrayList<>(merged.values());
    }

    @Override
    public JobDef upsertDialogSchedule(DialogJobSpec spec) {
        JobDef def = JobDialogOperations.buildDialogDef(spec,
                agent -> JobToolSupport.jobScopeForAgent(agent, spec.getWorkspaceDirectory()));
        JobDef existing = MapperHolder.INSTANCE.jobDefMapper.getByKey(def.getJobKey());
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
        MapperHolder.INSTANCE.jobDefMapper.upsert(def);
        log.info("Dialog job upserted: jobKey={}", def.getJobKey());
        return def;
    }
}
