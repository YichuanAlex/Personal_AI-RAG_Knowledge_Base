package com.winning.ihs.agentrt.job.standalone;

import com.winning.ihs.agentrt.base.api.DiskJobApiImpl;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.job.DiskJobStore;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.job.definition.JobDefRecord;
import com.winning.ihs.agentrt.job.definition.JobKey;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobHandlerRegistry;
import com.winning.ihs.agentrt.job.execute.JobResult;
import com.winning.ihs.agentrt.core.agtjob.JobLogFactory;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

import java.util.List;

/**
 * Disk 模式 Job 协调器 — 使用 {@link DiskJobStore} 持久化 JobDef 和 Todo。
 *
 * <p>替代纯内存队列（StandaloneJobQueue），进程重启后 pending Todo 从文件恢复继续执行。</p>
 */
@Component
@ConditionalOnProperty(prefix = "agentrt.job", name = "enabled", havingValue = "true")
public class StandaloneJobCoordinator {

    private static final Logger log = LoggerFactory.getLogger(StandaloneJobCoordinator.class);

    private final JobHandlerRegistry handlerRegistry;

    public StandaloneJobCoordinator(JobHandlerRegistry handlerRegistry) {
        this.handlerRegistry = handlerRegistry;
    }

    @PostConstruct
    public void init() {
        if (!isStandalone()) {
            log.info("StandaloneJobCoordinator skipped: not in disk mode");
            return;
        }

        DiskJobStore store = getStore();
        if (store == null) {
            log.warn("DiskJobStore not available, StandaloneJobCoordinator not functional");
            return;
        }

        // 注册 builtin memory JobDef（upsert 语义，重启不会重复注册）
        MemoryConfig.JobsConfig jobs = AgentRTProp.INSTANCE.getMemory().getJobs();
        long now = System.currentTimeMillis();

        if (jobs.getExtract().isEnabled()) {
            JobDef extractDef = buildMemoryDef("memory.extract", "memory.extract", jobs.getExtract().getInterval());
            store.upsertDef(extractDef);
            scheduleTodo(store, extractDef, now);
            log.info("Registered builtin job: memory.extract (disk)");
        }
        if (jobs.getConsolidate().isEnabled()) {
            JobDef consolidateDef = buildMemoryDef("memory.consolidate", "memory.consolidate", jobs.getConsolidate().getCron());
            store.upsertDef(consolidateDef);
            scheduleTodo(store, consolidateDef, now);
            log.info("Registered builtin job: memory.consolidate (disk)");
        }
        if (jobs.getMaintain().isEnabled()) {
            JobDef maintainDef = buildMemoryDef("memory.maintain", "memory.maintain", jobs.getMaintain().getCron());
            store.upsertDef(maintainDef);
            scheduleTodo(store, maintainDef, now);
            log.info("Registered builtin job: memory.maintain (disk)");
        }

        log.info("StandaloneJobCoordinator initialized with DiskJobStore");
    }

    @Scheduled(fixedDelayString = "${agentrt.job.scheduler.schedule-tick-ms:5000}")
    public void runnerTick() {
        if (!isStandalone()) return;
        DiskJobStore store = getStore();
        if (store == null) return;

        long now = System.currentTimeMillis();
        List<JobTodo> claimable = store.listClaimable(now, 1);
        if (claimable.isEmpty()) return;

        for (JobTodo todo : claimable) {
            executeOne(store, todo, now);
        }
    }

    /** 执行单个 Todo */
    private void executeOne(DiskJobStore store, JobTodo todo, long now) {
        // 认领
        boolean claimed = store.claimTodo(todo.getId(), "standalone", now, now);
        if (!claimed) return; // 被其他实例抢走或状态已变

        JobDef def = store.getDefByKey(todo.getJobKey());
        if (def == null) {
            log.warn("JobDef not found for todo {}: {}", todo.getId(), todo.getJobKey());
            store.updateTerminal(todo.getId(), "failed", now, 0, null, "JobDef not found: " + todo.getJobKey());
            return;
        }

        JobHandler handler = handlerRegistry.get(def.getHandler()).orElse(null);
        if (handler == null) {
            log.warn("Handler not found for todo {}: {}", todo.getId(), def.getHandler());
            store.updateTerminal(todo.getId(), "failed", now, 0, null, "Handler not found: " + def.getHandler());
            return;
        }

        long startMs = System.currentTimeMillis();
        try {
            JobResult result = handler.execute(new ExecutionContext(todo, def, "standalone"));
            long durationMs = System.currentTimeMillis() - startMs;
            String status = result.status() == JobResult.Status.SUCCESS ? "completed" : "failed";
            store.updateTerminal(todo.getId(), status, System.currentTimeMillis(), durationMs,
                result.summary(), result.errorMessage());
            appendJobLog(def.getJobKey(), status, result.summary());
            log.info("standalone job {} -> {} ({}ms)", def.getJobKey(), status, durationMs);

            // 执行完后调度下一次（fixed_delay 模式）
            scheduleNext(store, def, System.currentTimeMillis());

        } catch (Exception e) {
            long durationMs = System.currentTimeMillis() - startMs;
            store.updateTerminal(todo.getId(), "failed", System.currentTimeMillis(), durationMs,
                null, e.getMessage());
            appendJobLog(def.getJobKey(), "FAIL", e.getMessage());
            log.warn("standalone job {} failed: {}", def.getJobKey(), e.getMessage());
        }
    }

    /** 调度下一次 Todo */
    private void scheduleNext(DiskJobStore store, JobDef def, long afterMs) {
        if ("once".equals(def.getTriggerType())) return; // 一次性任务不再调度

        long nextFireMs;
        if ("fixed_delay".equals(def.getTriggerType())) {
            long intervalMs = parseIntervalMs(def.getTriggerExpr());
            nextFireMs = afterMs + intervalMs;
        } else if ("cron".equals(def.getTriggerType())) {
            // Disk 模式简化处理：cron 按 fixed_delay 间隔近似
            // 精确 cron 需要引入 CronExpression 库，Disk 模式降级即可
            long intervalMs = parseIntervalMs(def.getTriggerExpr());
            if (intervalMs > 0) {
                nextFireMs = afterMs + intervalMs;
            } else {
                // 纯 cron 表达式（含空格），使用默认 5 分钟间隔
                nextFireMs = afterMs + 5 * 60 * 1000;
            }
        } else {
            return;
        }

        scheduleTodo(store, def, nextFireMs);
        store.updateNextFire(def.getJobKey(), nextFireMs);
    }

    /** 创建 pending Todo */
    private void scheduleTodo(DiskJobStore store, JobDef def, long fireAtMs) {
        // 检查是否有重复 pending Todo
        List<JobTodo> existing = store.listPendingByJobKey(def.getJobKey());
        if (!existing.isEmpty()) return; // 已有 pending，不重复创建

        JobTodo todo = new JobTodo();
        todo.setId("job_std_" + System.currentTimeMillis() + "_" + def.getName());
        todo.setJobKey(def.getJobKey());
        todo.setFireAt(fireAtMs);
        todo.setStatus("pending");
        todo.setTriggerMode("cron");
        todo.setAttempt(1);
        todo.setShardIndex(0);
        todo.setShardTotal(1);
        todo.setParamsSnapshot(def.getParamsJson());
        todo.setCreatedAt(System.currentTimeMillis());
        store.insertTodo(todo);
    }

    private DiskJobStore getStore() {
        if (DiskJobApiImpl.INSTANCE != null) {
            return DiskJobApiImpl.INSTANCE.getStore();
        }
        return null;
    }

    private static boolean isStandalone() {
        return Storage.isDisk();
    }

    private static JobDef buildMemoryDef(String name, String handler, String intervalOrCron) {
        JobDef def = new JobDef();
        def.setJobKey(JobKey.of("builtin", "global", name).canonical());
        def.setSource("builtin");
        def.setScope("global");
        def.setName(name);
        def.setHandler(handler);
        def.setRunMode("BEAN");
        if (intervalOrCron != null && intervalOrCron.contains(" ")) {
            def.setTriggerType("cron");
            def.setTriggerExpr(intervalOrCron);
        } else {
            def.setTriggerType("fixed_delay");
            def.setTriggerExpr("fixed_delay:" + (intervalOrCron != null ? intervalOrCron : "5m"));
        }
        def.setRouteStrategy("any");
        def.setMisfireStrategy(JobDefRecord.MISFIRE_IGNORE);
        def.setBlockStrategy(JobDefRecord.BLOCK_SERIAL);
        def.setTimeoutSec(3600);
        def.setMaxRetries(0);
        def.setEnabled(1);
        def.setCreatedAt(System.currentTimeMillis());
        def.setUpdatedAt(System.currentTimeMillis());
        def.setNextFireAt(System.currentTimeMillis());
        return def;
    }

    /** 解析 fixed_delay:Ns/Nm/Nh 格式的间隔毫秒数 */
    private static long parseIntervalMs(String expr) {
        if (expr == null) return 5 * 60 * 1000; // 默认 5 分钟
        try {
            // 格式: fixed_delay:Ns / fixed_delay:Nm / fixed_delay:Nh
            String trimmed = expr.startsWith("fixed_delay:") ? expr.substring("fixed_delay:".length()) : expr;
            if (trimmed.endsWith("s")) {
                return Long.parseLong(trimmed.substring(0, trimmed.length() - 1)) * 1000;
            } else if (trimmed.endsWith("m")) {
                return Long.parseLong(trimmed.substring(0, trimmed.length() - 1)) * 60 * 1000;
            } else if (trimmed.endsWith("h")) {
                return Long.parseLong(trimmed.substring(0, trimmed.length() - 1)) * 3600 * 1000;
            } else {
                return Long.parseLong(trimmed); // 纯数字，当作秒
            }
        } catch (NumberFormatException e) {
            return 5 * 60 * 1000; // 解析失败，默认 5 分钟
        }
    }

    private void appendJobLog(String jobKey, String status, String message) {
        try {
            var dir = RunDirResolver.resolveJobLogDir(AgentRTProp.INSTANCE).toString();
            var config = new JobLogFactory.JobLogConfig(true, dir, "cronjob.log");
            JobLogFactory.get(config).append("INFO", "standalone " + jobKey + " " + status + " " + message, null);
        } catch (Exception e) {
            log.debug("standalone jobLog append skipped: {}", e.getMessage());
        }
    }
}
