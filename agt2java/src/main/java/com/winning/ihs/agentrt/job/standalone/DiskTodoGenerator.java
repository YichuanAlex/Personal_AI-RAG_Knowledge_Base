package com.winning.ihs.agentrt.job.standalone;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.job.DiskJobStore;
import com.winning.ihs.agentrt.job.definition.JobDefRecord;
import com.winning.ihs.agentrt.job.schedule.CronNextFireCalculator;
import com.winning.ihs.agentrt.job.schedule.JobNextFireSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Disk 模式 Todo 生成 — 对齐 DB 模式 {@link com.winning.ihs.agentrt.job.schedule.TodoGenerator}：
 * 扫描 {@link JobDef#nextFireAt}，为到期任务写入 pending {@link JobTodo}。
 */
public class DiskTodoGenerator {

    private static final Logger log = LoggerFactory.getLogger(DiskTodoGenerator.class);

    private final Supplier<DiskJobStore> storeSupplier;
    private final CronNextFireCalculator fireCalculator;

    public DiskTodoGenerator(Supplier<DiskJobStore> storeSupplier, CronNextFireCalculator fireCalculator) {
        this.storeSupplier = storeSupplier;
        this.fireCalculator = fireCalculator;
    }

    public int generateDueTodos(long horizonMs) {
        DiskJobStore store = storeSupplier.get();
        if (store == null) {
            return 0;
        }
        long now = System.currentTimeMillis();
        List<JobDef> due = store.listDue(now + horizonMs, 100);
        int created = 0;
        for (JobDef def : due) {
            if (def.getEnabled() != 1) {
                continue;
            }
            if (!shouldGenerate(store, def)) {
                advanceNextFire(store, def, now);
                continue;
            }
            long fireAt = def.getNextFireAt() > 0 ? def.getNextFireAt() : now;
            if (insertTodo(store, def, fireAt, triggerModeFor(def))) {
                created++;
            }
            if (JobDefRecord.MISFIRE_EXECUTE_ONCE.equals(def.getMisfireStrategy()) && fireAt < now - 1000) {
                insertTodo(store, def, fireAt, "misfire_compensate");
            }
            advanceNextFire(store, def, now);
        }
        if (created > 0) {
            log.debug("DiskTodoGenerator created {} pending todo(s)", created);
        }
        return created;
    }

    private boolean shouldGenerate(DiskJobStore store, JobDef def) {
        int active = store.countActiveByJobKey(def.getJobKey());
        String block = def.getBlockStrategy() != null ? def.getBlockStrategy() : JobDefRecord.BLOCK_SERIAL;
        if (active == 0) {
            return true;
        }
        return switch (block) {
            case JobDefRecord.BLOCK_SERIAL, JobDefRecord.BLOCK_DISCARD_LATER -> false;
            case JobDefRecord.BLOCK_COVER_EARLY -> {
                for (JobTodo running : store.listTodosByJobKey(def.getJobKey())) {
                    if ("running".equals(running.getStatus())) {
                        store.updateTodoStatus(running.getId(), "killed");
                    }
                }
                yield true;
            }
            default -> false;
        };
    }

    private boolean insertTodo(DiskJobStore store, JobDef def, long fireAt, String triggerMode) {
        List<JobTodo> pending = store.listPendingByJobKey(def.getJobKey());
        for (JobTodo existing : pending) {
            if (existing.getFireAt() == fireAt) {
                return false;
            }
        }
        JobTodo todo = new JobTodo();
        todo.setId("job_" + UUID.randomUUID().toString().replace("-", "").substring(0, 26));
        todo.setJobKey(def.getJobKey());
        todo.setFireAt(fireAt);
        todo.setStatus("pending");
        todo.setTriggerMode(triggerMode);
        todo.setAttempt(1);
        todo.setShardIndex(0);
        todo.setShardTotal(1);
        todo.setParamsSnapshot(def.getParamsJson());
        todo.setCreatedAt(System.currentTimeMillis());
        store.insertTodo(todo);
        return true;
    }

    private void advanceNextFire(DiskJobStore store, JobDef def, long now) {
        long next = JobNextFireSupport.nextFireAfterTodoGenerated(def, now, fireCalculator);
        store.updateNextFire(def.getJobKey(), next);
    }

    private static String triggerModeFor(JobDef def) {
        return "once".equals(def.getTriggerType()) ? "once" : "cron";
    }
}
