package com.winning.ihs.agentrt.job.execute;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.mapper.JobInstanceMapper;
import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.job.alarm.JobAlarmSink;
import com.winning.ihs.agentrt.job.config.JobProperties;
import com.winning.ihs.agentrt.job.control.JobExecutionReporter;
import com.winning.ihs.agentrt.job.logger.JobLogWriter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobExecutorTest {

    @Mock JobTodoMapper todoMapper;
    @Mock JobDefMapper defMapper;
    @Mock JobInstanceMapper instanceMapper;
    @Mock JobAlarmSink alarmSink;
    @Mock JobExecutionReporter reporter;
    @Mock JobLogWriter logWriter;
    @Mock JobRunThreadPool jobRunThreadPool;

    JobProperties properties;
    JobExecutor executor;

    @BeforeEach
    void setUp() {
        properties = new JobProperties();
        properties.setInstanceId("test-node");
        lenient().when(jobRunThreadPool.submit(any(Runnable.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, Runnable.class).run();
            return CompletableFuture.completedFuture(null);
        });
        var registry = new JobHandlerRegistry(List.of(new JobHandler() {
            @Override
            public String handlerName() { return "memory.daily"; }
            @Override
            public JobResult execute(ExecutionContext ctx) {
                return JobResult.success("ok");
            }
        }));
        executor = new JobExecutor(properties, todoMapper, defMapper, instanceMapper, registry,
                new RouteSelector(properties), new RunningJobRegistry(), alarmSink, reporter, logWriter,
                jobRunThreadPool);
    }

    @Test
    void completesSuccessTodo() throws Exception {
        JobTodo todo = pendingTodo("job_1");
        JobDef def = def("builtin:global:memory.daily", "memory.daily", 0);
        when(instanceMapper.listOnline(anyLong())).thenReturn(List.of());
        when(todoMapper.selectClaimableIds(anyLong(), anyInt())).thenReturn(List.of("job_1"));
        when(todoMapper.getById("job_1")).thenReturn(todo);
        when(defMapper.getByKey(todo.getJobKey())).thenReturn(def);
        when(todoMapper.claimById(eq("job_1"), any(), anyLong(), anyLong())).thenReturn(1);
        when(todoMapper.countPending()).thenReturn(0);

        executor.claimAndRunTick();
        Thread.sleep(500);

        verify(todoMapper).updateTerminal(eq("job_1"), eq("completed"), anyLong(), anyLong(), eq("ok"), isNull(), isNull());
        verify(reporter).report(any());
    }

    @Test
    void finalFailInvokesAlarm() throws Exception {
        JobTodo todo = pendingTodo("job_2");
        JobDef def = def("builtin:global:fail", "memory.daily", 0);
        when(instanceMapper.listOnline(anyLong())).thenReturn(List.of());
        when(todoMapper.selectClaimableIds(anyLong(), anyInt())).thenReturn(List.of("job_2"));
        when(todoMapper.getById("job_2")).thenReturn(todo);
        when(defMapper.getByKey(todo.getJobKey())).thenReturn(def);

        var failHandler = new JobHandlerRegistry(List.of(new JobHandler() {
            @Override
            public String handlerName() { return "memory.daily"; }
            @Override
            public JobResult execute(ExecutionContext ctx) { return JobResult.fail("boom"); }
        }));
        executor = new JobExecutor(properties, todoMapper, defMapper, instanceMapper, failHandler,
                new RouteSelector(properties), new RunningJobRegistry(), alarmSink, reporter, logWriter,
                jobRunThreadPool);
        when(todoMapper.claimById(eq("job_2"), any(), anyLong(), anyLong())).thenReturn(1);
        when(todoMapper.countPending()).thenReturn(0);

        executor.claimAndRunTick();
        Thread.sleep(500);

        verify(alarmSink).onFinalFail(any());
        verify(todoMapper).updateTerminal(eq("job_2"), eq("failed"), anyLong(), anyLong(), isNull(), eq("boom"), isNull());
    }

    private static JobTodo pendingTodo(String id) {
        JobTodo t = new JobTodo();
        t.setId(id);
        t.setJobKey("builtin:global:memory.daily");
        t.setStatus("pending");
        t.setAttempt(1);
        t.setFireAt(System.currentTimeMillis());
        return t;
    }

    private static JobDef def(String key, String handler, int maxRetries) {
        JobDef d = new JobDef();
        d.setJobKey(key);
        d.setHandler(handler);
        d.setTimeoutSec(600);
        d.setMaxRetries(maxRetries);
        d.setRetryIntervalSec(10);
        d.setRouteStrategy("any");
        return d;
    }
}
