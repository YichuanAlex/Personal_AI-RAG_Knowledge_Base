package com.winning.ihs.agentrt.core.job.alarm;

public interface JobAlarmSink {
    void onFinalFail(JobAlarmEvent event);
    void onTimeout(JobAlarmEvent event);
    void onSlowTask(JobAlarmEvent event);
    void onQueueBacklog(int pendingCount);
    void onInstanceOffline(String instanceId);
    void onRepeatedFail(String jobKey, int count);
}
