package com.winning.ihs.agentrt.core.job.schedule;

import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.job.def.JobDefRecord;
import com.winning.ihs.agentrt.core.job.def.JobDefRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class TodoGenerator {

    private static final Logger log = LoggerFactory.getLogger(TodoGenerator.class);

    private final JobDefRepository defRepository;
    private final JobTodoMapper todoMapper;
    private final CronNextFireCalculator fireCalculator;

    public TodoGenerator(JobDefRepository defRepository, JobTodoMapper todoMapper,
                         CronNextFireCalculator fireCalculator) {
        this.defRepository = defRepository;
        this.todoMapper = todoMapper;
        this.fireCalculator = fireCalculator;
    }

    public int generateDueTodos(long horizonMs) {
        long now = System.currentTimeMillis();
        List<JobDef> due = defRepository.listDue(now + horizonMs, 100);
        int created = 0;
        for (JobDef def : due) {
            if (def.getEnabled() != 1) {
                continue;
            }
            if (!shouldGenerate(def)) {
                advanceNextFire(def, now);
                continue;
            }
            long fireAt = def.getNextFireAt() > 0 ? def.getNextFireAt() : now;
            if (insertTodo(def, fireAt, "cron")) {
                created++;
            }
            if (JobDefRecord.MISFIRE_EXECUTE_ONCE.equals(def.getMisfireStrategy()) && fireAt < now - 1000) {
                insertTodo(def, fireAt, "misfire_compensate");
            }
            advanceNextFire(def, now);
        }
        return created;
    }

    private boolean shouldGenerate(JobDef def) {
        int active = todoMapper.countActiveByJobKey(def.getJobKey());
        String block = def.getBlockStrategy() != null ? def.getBlockStrategy() : JobDefRecord.BLOCK_SERIAL;
        if (active == 0) {
            return true;
        }
        return switch (block) {
            case JobDefRecord.BLOCK_SERIAL, JobDefRecord.BLOCK_DISCARD_LATER -> false;
            case JobDefRecord.BLOCK_COVER_EARLY -> {
                for (JobTodo running : todoMapper.listRunningByJobKey(def.getJobKey())) {
                    todoMapper.updateStatus(running.getId(), "killed");
                }
                yield true;
            }
            default -> false;
        };
    }

    private boolean insertTodo(JobDef def, long fireAt, String triggerMode) {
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
        try {
            todoMapper.insert(todo);
            return true;
        } catch (DataIntegrityViolationException e) {
            log.debug("duplicate todo jobKey={} fireAt={}", def.getJobKey(), fireAt);
            return false;
        }
    }

    private void advanceNextFire(JobDef def, long now) {
        long next = fireCalculator.nextFireAfter(def, Math.max(now, def.getNextFireAt()));
        if (JobDefRecord.MISFIRE_IGNORE.equals(def.getMisfireStrategy())) {
            while (next < now) {
                next = fireCalculator.nextFireAfter(def, next);
            }
        }
        defRepository.updateNextFire(def.getJobKey(), next);
    }
}
