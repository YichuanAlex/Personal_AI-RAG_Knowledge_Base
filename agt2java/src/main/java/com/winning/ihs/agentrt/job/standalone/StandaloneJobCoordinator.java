package com.winning.ihs.agentrt.job.standalone;

import com.winning.ihs.agentrt.base.api.DiskJobApiImpl;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.job.DiskJobStore;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.asset.bundle.BundleChecksum;
import com.winning.ihs.agentrt.asset.space.DgSpacePaths;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.job.definition.JobDefParseException;
import com.winning.ihs.agentrt.job.definition.JobDefRecord;
import com.winning.ihs.agentrt.job.definition.JobDefYamlParser;
import com.winning.ihs.agentrt.job.definition.JobKey;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobHandlerRegistry;
import com.winning.ihs.agentrt.job.execute.JobRunThreadPool;
import com.winning.ihs.agentrt.job.execute.JobResult;
import com.winning.ihs.agentrt.job.config.JobProperties;
import com.winning.ihs.agentrt.job.schedule.CronNextFireCalculator;
import com.winning.ihs.agentrt.job.schedule.JobNextFireSupport;
import com.winning.ihs.agentrt.tools.job.JobDialogOperations;
import com.winning.ihs.agentrt.core.agtjob.JobLogFactory;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Disk 模式 Job 协调器 — 使用 {@link DiskJobStore} 持久化 JobDef 和 Todo。
 *
 * <p>使用 DiskJobStore 持久化 JobDef 和 Todo，进程重启后 pending Todo 从文件恢复继续执行。</p>
 *
 * <p>启动时自动注册：
 * <ul>
 *   <li>builtin memory Job（memory.extract / consolidate / maintain）</li>
 *   <li>YAML 定义的 Job（扫描 dgspace 目录下 {@code *.job.yaml}）</li>
 * </ul></p>
 */
@Component
@ConditionalOnProperty(prefix = "agentrt.job", name = "enabled", havingValue = "true")
public class StandaloneJobCoordinator {

    private static final Logger log = LoggerFactory.getLogger(StandaloneJobCoordinator.class);

    private final JobHandlerRegistry handlerRegistry;
    private final JobDefYamlParser yamlParser;
    private final JobProperties jobProperties;
    private final DiskTodoGenerator todoGenerator;
    private final JobRunThreadPool jobRunThreadPool;

    public StandaloneJobCoordinator(JobHandlerRegistry handlerRegistry, JobDefYamlParser yamlParser,
                                      JobProperties jobProperties, CronNextFireCalculator fireCalculator,
                                      JobRunThreadPool jobRunThreadPool) {
        this.handlerRegistry = handlerRegistry;
        this.yamlParser = yamlParser;
        this.jobProperties = jobProperties;
        this.todoGenerator = new DiskTodoGenerator(this::getStore, fireCalculator);
        this.jobRunThreadPool = jobRunThreadPool;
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

        // 1. 注册 builtin memory JobDef
        registerBuiltinDefs(store);

        // 2. 清理遗留的终态 Todo 文件
        purgeTerminalTodos(store);

        // 3. 扫描 YAML 定义的 JobDef
        int yamlCount = scanYamlDefs(store);

        log.info("StandaloneJobCoordinator initialized with DiskJobStore (builtin + {} YAML defs)", yamlCount);
    }

    // ==================== builtin 注册 ====================

    private void registerBuiltinDefs(DiskJobStore store) {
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
    }

    // ==================== YAML 扫描 ====================

    /** 扫描 dgspace 目录下的 *.job.yaml，解析并写入 DiskJobStore */
    private int scanYamlDefs(DiskJobStore store) {
        if (!DgspaceService.isEnabled()) {
            log.info("DgspaceService not enabled, skipping YAML job scan");
            return 0;
        }

        AgentRTProp props = AgentRTProp.INSTANCE;
        int count = 0;

        // system repo
        count += scanRepoYamlJobs(store, DgSpacePaths.systemRepo(props), "workspace:system");

        // agents repo — 每个 agent 的 .agent/jobs/
        Path agentsRoot = DgSpacePaths.agentsRepo(props);
        if (Files.isDirectory(agentsRoot)) {
            try (Stream<Path> stream = Files.list(agentsRoot)) {
                for (Path agentDir : stream.filter(Files::isDirectory).sorted().toList()) {
                    String agentId = agentDir.getFileName().toString();
                    if (agentId.startsWith(".")) continue;
                    Path dotAgent = agentDir.resolve(DgSpacePaths.AGENT_CONFIG_DIR);
                    count += scanDirectoryYamlJobs(store, dotAgent.resolve("jobs"), "workspace:agent-" + agentId);
                }
            } catch (IOException e) {
                log.warn("Failed to list agents for YAML job scan: {}", e.getMessage());
            }
        }

        // doppel repo — 每个用户的 jobs/
        Path doppelRoot = DgSpacePaths.doppelRoot(props);
        if (Files.isDirectory(doppelRoot)) {
            try (Stream<Path> stream = Files.list(doppelRoot)) {
                for (Path userDir : stream.filter(Files::isDirectory).sorted().toList()) {
                    String userId = userDir.getFileName().toString();
                    if (userId.startsWith(".")) continue;
                    count += scanRepoYamlJobs(store, userDir, "workspace:user-" + userId);
                }
            } catch (IOException e) {
                log.warn("Failed to list doppel users for YAML job scan: {}", e.getMessage());
            }
        }

        if (count > 0) {
            log.info("YAML job scan: {} definition(s) upserted to DiskJobStore", count);
        }
        return count;
    }

    private int scanRepoYamlJobs(DiskJobStore store, Path repoRoot, String scope) {
        if (!Files.isDirectory(repoRoot)) return 0;
        int count = 0;
        Path sharedRoot = DgSpacePaths.userSharedDir(repoRoot);
        if (Files.isDirectory(sharedRoot)) {
            count += scanDirectoryYamlJobs(store, sharedRoot.resolve("jobs"), scope);
        }
        count += scanDirectoryYamlJobs(store, repoRoot.resolve("jobs"), scope);
        return count;
    }

    /** 扫描单个目录下的 *.job.yaml 文件 */
    private int scanDirectoryYamlJobs(DiskJobStore store, Path jobsRoot, String scope) {
        if (!Files.isDirectory(jobsRoot)) return 0;

        List<Path> files;
        try (Stream<Path> walk = Files.walk(jobsRoot)) {
            files = walk.filter(Files::isRegularFile)
                .filter(p -> p.getFileName().toString().endsWith(".job.yaml"))
                .toList();
        } catch (IOException e) {
            log.warn("YAML job scan failed for {}: {}", jobsRoot, e.getMessage());
            return 0;
        }

        int upserts = 0;
        for (Path file : files) {
            if (upsertYamlFile(store, file, scope)) {
                upserts++;
            }
        }
        return upserts;
    }

    /** 解析单个 YAML 文件并写入 DiskJobStore（checksum 变化时才更新） */
    private boolean upsertYamlFile(DiskJobStore store, Path file, String scope) {
        try {
            String checksum = BundleChecksum.calculateChecksum(file.toString());
            JobDefYamlParser.ParsedJobDef parsed = yamlParser.parse(file);
            String jobKey = JobKey.of("resource", scope, parsed.getName()).canonical();

            // checksum 未变则跳过（幂等）
            JobDef existing = store.getDefByKey(jobKey);
            if (existing != null && checksum.equals(existing.getChecksum())) {
                return false;
            }

            JobDef def = yamlParser.toJobDef(parsed, scope, checksum, handlerRegistry);

            // 版本号递增
            int nextVersion = existing != null ? existing.getVersion() + 1 : 1;
            def.setVersion(nextVersion);
            if (existing != null) {
                def.setCreatedAt(existing.getCreatedAt());
            } else {
                def.setCreatedAt(System.currentTimeMillis());
            }
            def.setUpdatedAt(System.currentTimeMillis());

            store.upsertDef(def);

            // 首次注册时调度初始 Todo
            if (existing == null && def.getEnabled() == 1) {
                scheduleTodo(store, def, System.currentTimeMillis());
            }

            log.info("YAML job upserted (disk): jobKey={} file={}", jobKey, file);
            return true;
        } catch (JobDefParseException e) {
            log.warn("Skip invalid YAML job file {}: {}", file, e.getMessage());
            return false;
        } catch (Exception e) {
            log.warn("Failed to upsert YAML job from {}: {}", file, e.getMessage());
            return false;
        }
    }

    // ==================== 调度执行 ====================

    @Scheduled(fixedDelayString = "${agentrt.job.scheduler.schedule-tick-ms:5000}")
    public void runnerTick() {
        if (!isStandalone()) return;
        DiskJobStore store = getStore();
        if (store == null) return;

        long tickMs = jobProperties.getScheduler().getScheduleTickMs();
        todoGenerator.generateDueTodos(tickMs);

        long now = System.currentTimeMillis();
        int batchSize = jobProperties.getExecutor().getClaimBatchSize();
        List<JobTodo> claimable = store.listClaimable(now, batchSize);
        if (claimable.isEmpty()) return;

        for (JobTodo todo : claimable) {
            if (!store.claimTodo(todo.getId(), "standalone", now, now)) {
                continue;
            }
            JobDef def = store.getDefByKey(todo.getJobKey());
            if (def == null) {
                log.warn("JobDef not found for todo {}: {}", todo.getId(), todo.getJobKey());
                store.updateTerminal(todo.getId(), "failed", now, 0, null,
                        "JobDef not found: " + todo.getJobKey());
                store.deleteTodo(todo.getId());
                continue;
            }
            if (JobDialogOperations.isDialog(def)) {
                JobTodo claimed = store.getTodoById(todo.getId());
                JobDialogOperations.beginExecution(def, claimed != null ? claimed : todo);
                store.upsertDef(def);
            }
            String todoId = todo.getId();
            jobRunThreadPool.submit(() -> executeClaimed(store, todoId, now));
        }
    }

    /** 执行已 claim 的 Todo（在线程池中运行） */
    private void executeClaimed(DiskJobStore store, String todoId, long claimMs) {
        JobTodo todo = store.getTodoById(todoId);
        if (todo == null) {
            return;
        }
        executeOne(store, todo, claimMs);
    }

    /** 执行单个 Todo（调用前须已 claim） */
    private void executeOne(DiskJobStore store, JobTodo todo, long now) {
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

            if (JobDialogOperations.isDialog(def)) {
                JobTodo finished = store.getTodoById(todo.getId());
                JobDialogOperations.recordExecution(def, finished != null ? finished : todo, status,
                        System.currentTimeMillis(), result.summary());
                store.upsertDef(def);
            }

            // 终态 Todo 已记录到 JobLog，删除文件避免累积
            store.deleteTodo(todo.getId());

        } catch (Exception e) {
            long durationMs = System.currentTimeMillis() - startMs;
            store.updateTerminal(todo.getId(), "failed", System.currentTimeMillis(), durationMs,
                null, e.getMessage());
            appendJobLog(def.getJobKey(), "FAIL", e.getMessage());
            log.warn("standalone job {} failed: {}", def.getJobKey(), e.getMessage());

            if (JobDialogOperations.isDialog(def)) {
                JobTodo finished = store.getTodoById(todo.getId());
                JobDialogOperations.recordExecution(def, finished != null ? finished : todo, "failed",
                        System.currentTimeMillis(), e.getMessage());
                store.upsertDef(def);
            }

            // 失败的 Todo 也删除文件（结果已记录到 JobLog）
            store.deleteTodo(todo.getId());
        }
    }

    // ==================== Todo 调度（启动时 immediate 首次触发） ====================

    /** 创建 pending Todo（去重：已有 pending 则不重复） */
    private void scheduleTodo(DiskJobStore store, JobDef def, long fireAtMs) {
        List<JobTodo> existing = store.listPendingByJobKey(def.getJobKey());
        if (!existing.isEmpty()) return;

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

    // ==================== 辅助方法 ====================

    /** 启动时清理遗留的终态 Todo 文件 */
    private void purgeTerminalTodos(DiskJobStore store) {
        List<JobTodo> terminal = store.listTerminalTodos();
        int purged = 0;
        for (JobTodo t : terminal) {
            store.deleteTodo(t.getId());
            purged++;
        }
        if (purged > 0) {
            log.info("Purged {} terminal JobTodo files on startup", purged);
        }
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
        def.setNextFireAt(JobNextFireSupport.initialNextFire(def, System.currentTimeMillis()));
        return def;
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
