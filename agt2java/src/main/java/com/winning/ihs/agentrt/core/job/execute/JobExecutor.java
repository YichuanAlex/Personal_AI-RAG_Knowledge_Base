package com.winning.ihs.agentrt.core.job.execute;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.mapper.JobInstanceMapper;
import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.job.alarm.JobAlarmEvent;
import com.winning.ihs.agentrt.core.job.alarm.JobAlarmSink;
import com.winning.ihs.agentrt.core.job.config.JobProperties;
import com.winning.ihs.agentrt.core.job.controlplane.JobExecutionReport;
import com.winning.ihs.agentrt.core.job.controlplane.JobExecutionReporter;
import com.winning.ihs.agentrt.core.job.log.JobLogWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;

@Component
public class JobExecutor {

    private static final Logger log = LoggerFactory.getLogger(JobExecutor.class);

    private final JobProperties properties;
    private final JobTodoMapper todoMapper;
    private final JobDefMapper defMapper;
    private final JobInstanceMapper instanceMapper;
    private final JobHandlerRegistry handlerRegistry;
    private final RouteSelector routeSelector;
    private final RunningJobRegistry runningRegistry;
    private final JobAlarmSink alarmSink;
    private final JobExecutionReporter reporter;
    private final JobLogWriter logWriter;
    private final ExecutorService pool;

    public JobExecutor(JobProperties properties, JobTodoMapper todoMapper, JobDefMapper defMapper,
                       JobInstanceMapper instanceMapper, JobHandlerRegistry handlerRegistry,
                       RouteSelector routeSelector, RunningJobRegistry runningRegistry,
                       JobAlarmSink alarmSink, JobExecutionReporter reporter, JobLogWriter logWriter) {
        this.properties = properties;
        this.todoMapper = todoMapper;
        this.defMapper = defMapper;
        this.instanceMapper = instanceMapper;
        this.handlerRegistry = handlerRegistry;
        this.routeSelector = routeSelector;
        this.runningRegistry = runningRegistry;
        this.alarmSink = alarmSink;
        this.reporter = reporter;
        this.logWriter = logWriter;
        var ex = properties.getExecutor();
        this.pool = new ThreadPoolExecutor(
                ex.getCoreThreads(), ex.getMaxThreads(), 60L, java.util.concurrent.TimeUnit.SECONDS,
                new java.util.concurrent.LinkedBlockingQueue<>(ex.getQueueCapacity()),
                new ThreadPoolExecutor.CallerRunsPolicy());
    }

    public void claimAndRunTick() {
        long now = System.currentTimeMillis();
        var online = instanceMapper.listOnline(now);
        List<String> ids = todoMapper.selectClaimableIds(now, properties.getExecutor().getClaimBatchSize());
        for (String id : ids) {
            JobTodo todo = todoMapper.getById(id);
            if (todo == null) continue;
            JobDef def = defMapper.getByKey(todo.getJobKey());
            if (def == null) continue;
            if (!routeSelector.canClaim(def, online)) continue;
            if (todoMapper.claimById(id, properties.getInstanceId(), now, now) != 1) continue;
            var future = pool.submit(() -> runOne(id));
            runningRegistry.register(id, future);
        }
        int pending = todoMapper.countPending();
        if (pending > properties.getAlarm().getQueueBacklogThreshold()) {
            alarmSink.onQueueBacklog(pending);
        }
    }

    private void runOne(String todoId) {
        long start = System.currentTimeMillis();
        try {
            JobTodo todo = todoMapper.getById(todoId);
            JobDef def = defMapper.getByKey(todo.getJobKey());
            logWriter.info(def.getHandler(), todoId, todo.getJobKey(), "job started");
            JobHandler handler = handlerRegistry.get(def.getHandler())
                    .orElseThrow(() -> new IllegalStateException("unknown handler: " + def.getHandler()));
            JobResult result = handler.execute(new ExecutionContext(todo, def, properties.getInstanceId()));
            long duration = System.currentTimeMillis() - start;
            if (result.status() == JobResult.Status.SUCCESS) {
                finish(todo, def, "completed", result.summary(), null, duration);
            } else {
                handleFailure(todo, def, result.errorMessage(), duration);
            }
            if (duration > def.getTimeoutSec() * 800L) {
                alarmSink.onSlowTask(new JobAlarmEvent(def.getJobKey(), todoId, def.getOwner(), "slow", duration, todo.getAttempt()));
            }
        } catch (Exception e) {
            log.error("job run failed todoId={}: {}", todoId, e.getMessage(), e);
            JobTodo todo = todoMapper.getById(todoId);
            JobDef def = defMapper.getByKey(todo != null ? todo.getJobKey() : "");
            if (todo != null && def != null) {
                handleFailure(todo, def, e.getMessage(), System.currentTimeMillis() - start);
            }
        } finally {
            runningRegistry.unregister(todoId);
        }
    }

    private void handleFailure(JobTodo todo, JobDef def, String error, long durationMs) {
        int attempt = todo.getAttempt();
        if (attempt <= def.getMaxRetries()) {
            long fireAt = System.currentTimeMillis() + def.getRetryIntervalSec() * 1000L;
            todoMapper.rescheduleForRetry(todo.getId(), fireAt, attempt + 1, error);
        } else {
            finish(todo, def, "failed", null, error, durationMs);
            alarmSink.onFinalFail(new JobAlarmEvent(def.getJobKey(), todo.getId(), def.getOwner(), error, durationMs, attempt));
        }
    }

    private void finish(JobTodo todo, JobDef def, String status, String summary, String error, long durationMs) {
        long now = System.currentTimeMillis();
        todoMapper.updateTerminal(todo.getId(), status, now, durationMs, summary, error, null);
        logWriter.info(def.getHandler(), todo.getId(), def.getJobKey(), "job " + status);
        reporter.report(new JobExecutionReport(
                todo.getId(), def.getPlatformTaskId(), properties.getInstanceId(),
                status.toUpperCase(), summary, durationMs, error));
    }
}
