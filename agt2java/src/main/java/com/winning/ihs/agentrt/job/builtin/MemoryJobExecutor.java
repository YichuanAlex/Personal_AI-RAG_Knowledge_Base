package com.winning.ihs.agentrt.job.builtin;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.chat.resolve.BuiltinJobRegistry;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.job.DiskJobStore;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.base.api.DiskJobApiImpl;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobHandlerRegistry;
import com.winning.ihs.agentrt.job.execute.JobResult;
import com.winning.ihs.agentrt.job.definition.JobDefRecord;
import com.winning.ihs.agentrt.job.definition.JobKey;
import com.winning.ihs.agentrt.job.schedule.CronNextFireCalculator;
import com.winning.ihs.agentrt.job.schedule.JobNextFireSupport;
import com.winning.ihs.agentrt.job.standalone.DiskTodoGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Memory 内置 Job 执行器 — 始终装配，内部按 {@code agentrt.memory.enabled} 决定行为。
 *
 * <p>拆分自 {@code StandaloneJobCoordinator.registerBuiltinDefs / runnerTick}：
 * <ul>
 *   <li>{@code @PostConstruct} 注册 memory.extract/consolidate/maintain 三个 JobDef 到 DiskJobStore</li>
 *   <li>{@code @Scheduled} 自有 runnerTick：生成到期 Todo + claim + 自有线程池执行</li>
 *   <li>不依赖 {@code JobRunThreadPool}（那个受 job 子系统启停限制）</li>
 *   <li>memory.enabled=false 时，把遗留 memory.* def 标记为 enabled=0（catalog 显示"暂停"），runnerTick 直接 return</li>
 * </ul></p>
 *
 * <p>独立于 {@code agentrt.job.enabled}：job 子系统关闭时 memory.* 仍可由本执行器调度。</p>
 */
@Component
public class MemoryJobExecutor {

    private static final Logger log = LoggerFactory.getLogger(MemoryJobExecutor.class);

    public static volatile MemoryJobExecutor INSTANCE;

    private final JobHandlerRegistry handlerRegistry;
    private final ExecutorService executor;
    private final DiskTodoGenerator todoGenerator;

    public MemoryJobExecutor(JobHandlerRegistry handlerRegistry, CronNextFireCalculator fireCalculator) {
        this.handlerRegistry = handlerRegistry;
        this.executor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "memory-job-exec");
            t.setDaemon(true);
            return t;
        });
        this.todoGenerator = new DiskTodoGenerator(this::getStore, fireCalculator);
        INSTANCE = this;
    }

    @PostConstruct
    public void init() {
        if (!Storage.isDisk()) {
            log.info("MemoryJobExecutor skipped: not in disk mode");
            return;
        }
        DiskJobStore store = getStore();
        if (store == null) {
            log.warn("DiskJobStore not available, MemoryJobExecutor not functional");
            return;
        }

        // 清理遗留的 memory.* 终态 Todo
        purgeTerminalMemoryTodos(store);

        boolean memoryEnabled = AgentRTProp.INSTANCE.getMemory().isEnabled();
        if (!memoryEnabled) {
            // memory 关闭：把遗留的 memory.* def 标记为 enabled=0（catalog 显示"暂停"），不调度
            disableMemoryDefs(store);
            log.info("MemoryJobExecutor initialized but memory.enabled=false — memory.* defs marked paused");
            return;
        }

        // memory 启用：注册 memory.* JobDef + 调度初始 Todo
        registerMemoryDefs(store);
        log.info("MemoryJobExecutor initialized (memory.extract/consolidate/maintain)");
    }

    @PreDestroy
    public void destroy() {
        executor.shutdownNow();
        try {
            executor.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ==================== 调度执行 ====================

    @Scheduled(fixedDelayString = "${agentrt.memory.jobs.tick-ms:5000}")
    public void runnerTick() {
        if (!Storage.isDisk()) return;
        if (!AgentRTProp.INSTANCE.getMemory().isEnabled()) return;
        DiskJobStore store = getStore();
        if (store == null) return;

        // 生成到期 Todo（全量扫描，但只有 memory.* 会在 store 里被 register）
        todoGenerator.generateDueTodos(5_000L);

        long now = System.currentTimeMillis();
        List<JobTodo> claimable = store.listClaimable(now, 20).stream()
                .filter(t -> isMemoryJobKey(t.getJobKey()))
                .toList();
        if (claimable.isEmpty()) return;

        for (JobTodo todo : claimable) {
            if (!store.claimTodo(todo.getId(), "memory-executor", now, now)) {
                continue;
            }
            executor.submit(() -> executeOne(store, todo.getId()));
        }
    }

    private void executeOne(DiskJobStore store, String todoId) {
        JobTodo todo = store.getTodoById(todoId);
        if (todo == null) return;
        JobDef def = store.getDefByKey(todo.getJobKey());
        if (def == null) {
            log.warn("JobDef not found for memory todo {}: {}", todo.getId(), todo.getJobKey());
            store.updateTerminal(todo.getId(), "failed", System.currentTimeMillis(), 0, null,
                    "JobDef not found: " + todo.getJobKey());
            store.deleteTodo(todo.getId());
            return;
        }

        JobHandler handler = handlerRegistry.get(def.getHandler()).orElse(null);
        if (handler == null) {
            log.warn("Handler not found for memory todo {}: {}", todo.getId(), def.getHandler());
            store.updateTerminal(todo.getId(), "failed", System.currentTimeMillis(), 0, null,
                    "Handler not found: " + def.getHandler());
            store.deleteTodo(todo.getId());
            return;
        }

        long startMs = System.currentTimeMillis();
        try {
            JobResult result = handler.execute(new ExecutionContext(todo, def, "memory-executor"));
            long durationMs = System.currentTimeMillis() - startMs;
            String status = result.status() == JobResult.Status.SUCCESS ? "completed" : "failed";
            store.updateTerminal(todo.getId(), status, System.currentTimeMillis(), durationMs,
                    result.summary(), result.errorMessage());
            log.info("memory job {} -> {} ({}ms)", def.getJobKey(), status, durationMs);
            store.deleteTodo(todo.getId());
        } catch (Exception e) {
            long durationMs = System.currentTimeMillis() - startMs;
            store.updateTerminal(todo.getId(), "failed", System.currentTimeMillis(), durationMs,
                    null, e.getMessage());
            log.warn("memory job {} failed: {}", def.getJobKey(), e.getMessage());
            store.deleteTodo(todo.getId());
        }
    }

    // ==================== builtin 注册 ====================

    /** memory.enabled=false 时，把遗留的 memory.* def 标记为 enabled=0（catalog 显示"暂停"） */
    private void disableMemoryDefs(DiskJobStore store) {
        List<JobDef> globalDefs = store.listDefsByScope("global");
        for (JobDef def : globalDefs) {
            if (def.getJobKey() != null && def.getJobKey().startsWith(BuiltinJobRegistry.MEMORY_JOB_KEY_PREFIX)
                    && def.getEnabled() == 1) {
                store.enableDef(def.getJobKey(), false);
                store.updateNextFire(def.getJobKey(), 0L);
                log.info("MemoryJobExecutor marked memory.* def paused (memory.enabled=false): {}", def.getJobKey());
            }
        }
    }

    private void registerMemoryDefs(DiskJobStore store) {
        MemoryConfig.JobsConfig jobs = AgentRTProp.INSTANCE.getMemory().getJobs();
        long now = System.currentTimeMillis();

        if (jobs.getExtract().isEnabled()) {
            JobDef extractDef = buildMemoryDef("memory.extract", "memory.extract", jobs.getExtract().getInterval());
            store.upsertDef(extractDef);
            scheduleInitialTodo(store, extractDef, now);
            log.info("Registered builtin memory job: memory.extract");
        }
        if (jobs.getConsolidate().isEnabled()) {
            JobDef consolidateDef = buildMemoryDef("memory.consolidate", "memory.consolidate", jobs.getConsolidate().getCron());
            store.upsertDef(consolidateDef);
            scheduleInitialTodo(store, consolidateDef, now);
            log.info("Registered builtin memory job: memory.consolidate");
        }
        if (jobs.getMaintain().isEnabled()) {
            JobDef maintainDef = buildMemoryDef("memory.maintain", "memory.maintain", jobs.getMaintain().getCron());
            store.upsertDef(maintainDef);
            scheduleInitialTodo(store, maintainDef, now);
            log.info("Registered builtin memory job: memory.maintain");
        }
    }

    private void scheduleInitialTodo(DiskJobStore store, JobDef def, long fireAtMs) {
        List<JobTodo> existing = store.listPendingByJobKey(def.getJobKey());
        if (!existing.isEmpty()) return;
        JobTodo todo = new JobTodo();
        todo.setId("job_mem_" + UUID.randomUUID().toString().replace("-", "").substring(0, 22));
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

    private void purgeTerminalMemoryTodos(DiskJobStore store) {
        List<JobTodo> terminal = store.listTerminalTodos().stream()
                .filter(t -> isMemoryJobKey(t.getJobKey()))
                .toList();
        for (JobTodo t : terminal) {
            store.deleteTodo(t.getId());
        }
        if (!terminal.isEmpty()) {
            log.info("Purged {} terminal memory.* JobTodo files on startup", terminal.size());
        }
    }

    // ==================== 辅助 ====================

    private DiskJobStore getStore() {
        if (DiskJobApiImpl.INSTANCE != null) {
            return DiskJobApiImpl.INSTANCE.getStore();
        }
        return null;
    }

    private static boolean isMemoryJobKey(String jobKey) {
        return jobKey != null && jobKey.startsWith(BuiltinJobRegistry.MEMORY_JOB_KEY_PREFIX);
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
        def.setNextFireAt(JobNextFireSupport.initialNextFire(def, System.currentTimeMillis()));
        return def;
    }
}
