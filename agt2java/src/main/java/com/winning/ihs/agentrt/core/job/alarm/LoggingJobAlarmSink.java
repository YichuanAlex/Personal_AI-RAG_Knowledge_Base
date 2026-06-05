package com.winning.ihs.agentrt.core.job.alarm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LoggingJobAlarmSink implements JobAlarmSink {

    private static final Logger log = LoggerFactory.getLogger(LoggingJobAlarmSink.class);

    @Override
    public void onFinalFail(JobAlarmEvent event) {
        log.warn("job final fail jobKey={} todoId={} msg={}", event.jobKey(), event.todoId(), event.message());
    }

    @Override
    public void onTimeout(JobAlarmEvent event) {
        log.warn("job timeout jobKey={} todoId={}", event.jobKey(), event.todoId());
    }

    @Override
    public void onSlowTask(JobAlarmEvent event) {
        log.warn("job slow task jobKey={} todoId={} durationMs={}", event.jobKey(), event.todoId(), event.durationMs());
    }

    @Override
    public void onQueueBacklog(int pendingCount) {
        log.warn("job queue backlog pending={}", pendingCount);
    }

    @Override
    public void onInstanceOffline(String instanceId) {
        log.warn("job instance offline instanceId={}", instanceId);
    }

    @Override
    public void onRepeatedFail(String jobKey, int count) {
        log.warn("job repeated fail jobKey={} count={}", jobKey, count);
    }
}
