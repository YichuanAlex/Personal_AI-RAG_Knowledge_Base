package com.winning.ihs.agentrt.core.job.monitor;

import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.job.alarm.JobAlarmEvent;
import com.winning.ihs.agentrt.core.job.alarm.JobAlarmSink;
import com.winning.ihs.agentrt.core.job.config.JobProperties;
import org.springframework.stereotype.Component;

@Component
public class JobMonitor {

    private final JobTodoMapper todoMapper;
    private final JobProperties properties;
    private final JobAlarmSink alarmSink;

    public JobMonitor(JobTodoMapper todoMapper, JobProperties properties, JobAlarmSink alarmSink) {
        this.todoMapper = todoMapper;
        this.properties = properties;
        this.alarmSink = alarmSink;
    }

    public void checkBacklog() {
        int pending = todoMapper.countPending();
        if (pending >= properties.getAlarm().getQueueBacklogThreshold()) {
            alarmSink.onQueueBacklog(pending);
        }
    }

    /** 任务完成时检查是否触发慢任务告警（duration &lt; 0.8 * timeout 不告警）。 */
    public void onTaskComplete(JobDef def, String todoId, long durationMs) {
        if (def == null) {
            return;
        }
        long threshold = (long) (def.getTimeoutSec() * 800L);
        if (durationMs >= threshold) {
            alarmSink.onSlowTask(new JobAlarmEvent(def.getJobKey(), todoId, def.getOwner(),
                    "slow", durationMs, 0));
        }
    }
}
