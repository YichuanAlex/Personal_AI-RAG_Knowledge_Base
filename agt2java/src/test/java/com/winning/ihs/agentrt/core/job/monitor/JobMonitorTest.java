package com.winning.ihs.agentrt.core.job.monitor;

import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.job.alarm.JobAlarmSink;
import com.winning.ihs.agentrt.core.job.config.JobProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobMonitorTest {

    @Mock JobTodoMapper todoMapper;
    @Mock JobAlarmSink alarmSink;

    @Test
    void backlogTriggersAlarm() {
        JobProperties props = new JobProperties();
        props.getAlarm().setQueueBacklogThreshold(50);
        when(todoMapper.countPending()).thenReturn(60);
        JobMonitor monitor = new JobMonitor(todoMapper, props, alarmSink);

        monitor.checkBacklog();

        verify(alarmSink).onQueueBacklog(60);
    }

    @Test
    void slowTaskNotTriggeredUnderThreshold() {
        JobProperties props = new JobProperties();
        JobMonitor monitor = new JobMonitor(todoMapper, props, alarmSink);
        JobDef def = new JobDef();
        def.setJobKey("k");
        def.setTimeoutSec(100);
        monitor.onTaskComplete(def, "todo-1", 50_000L);
        verify(alarmSink, never()).onSlowTask(any());
    }
}
