package com.winning.ihs.agentrt.core.job.watchdog;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.job.alarm.JobAlarmEvent;
import com.winning.ihs.agentrt.core.job.alarm.JobAlarmSink;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.core.job.execute.HeadlessPromptRunner;
import com.winning.ihs.agentrt.core.job.execute.RunningJobRegistry;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class JobWatchdog {

    private final JobTodoMapper todoMapper;
    private final JobDefMapper defMapper;
    private final RunningJobRegistry runningRegistry;
    private final JobAlarmSink alarmSink;

    public JobWatchdog(JobTodoMapper todoMapper, JobDefMapper defMapper,
                       RunningJobRegistry runningRegistry, JobAlarmSink alarmSink) {
        this.todoMapper = todoMapper;
        this.defMapper = defMapper;
        this.runningRegistry = runningRegistry;
        this.alarmSink = alarmSink;
    }

    public void scan() {
        long now = System.currentTimeMillis();
        List<JobTodo> stale = todoMapper.listRunning();
        for (JobTodo todo : stale) {
            JobDef def = defMapper.getByKey(todo.getJobKey());
            if (def == null) continue;
            long started = todo.getStartedAt() != null ? todo.getStartedAt() : now;
            if (now - started < def.getTimeoutSec() * 1000L) {
                continue;
            }
            runningRegistry.cancel(todo.getId());
            if (PromptService.INSTANCE != null && "prompt.run".equals(def.getHandler())) {
                PromptService.INSTANCE.requestAbort(HeadlessPromptRunner.jobSessionId(todo.getId()));
            }
            todoMapper.updateStatus(todo.getId(), "timeout");
            alarmSink.onTimeout(new JobAlarmEvent(def.getJobKey(), todo.getId(), def.getOwner(), "timeout", now - started, todo.getAttempt()));
        }
    }
}
