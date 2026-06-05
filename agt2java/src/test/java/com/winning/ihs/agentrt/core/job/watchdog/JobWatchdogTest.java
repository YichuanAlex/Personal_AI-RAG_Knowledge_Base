package com.winning.ihs.agentrt.core.job.watchdog;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.job.alarm.JobAlarmSink;
import com.winning.ihs.agentrt.core.job.execute.RunningJobRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.concurrent.FutureTask;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobWatchdogTest {

    @Mock JobTodoMapper todoMapper;
    @Mock JobDefMapper defMapper;
    @Mock JobAlarmSink alarmSink;

    @Test
    void marksTimeoutAndKillsRegistry() {
        RunningJobRegistry registry = new RunningJobRegistry();
        registry.register("todo-1", new FutureTask<>(() -> null));
        JobWatchdog watchdog = new JobWatchdog(todoMapper, defMapper, registry, alarmSink);

        JobTodo todo = new JobTodo();
        todo.setId("todo-1");
        todo.setJobKey("builtin:global:memory.daily");
        todo.setStatus("running");
        todo.setStartedAt(System.currentTimeMillis() - 120_000);

        JobDef def = new JobDef();
        def.setJobKey(todo.getJobKey());
        def.setTimeoutSec(60);

        when(todoMapper.listRunning()).thenReturn(List.of(todo));
        when(defMapper.getByKey(todo.getJobKey())).thenReturn(def);

        watchdog.scan();

        verify(todoMapper).updateStatus("todo-1", "timeout");
        verify(alarmSink).onTimeout(any());
    }
}
