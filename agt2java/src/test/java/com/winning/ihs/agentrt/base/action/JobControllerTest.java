package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.api.JobApi;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.api.JobApiImpl;
import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.job.config.JobProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobControllerTest {

    @Mock JobDefMapper defMapper;
    @Mock JobTodoMapper todoMapper;

    private JobController controller;
    private JobApi jobApi;

    @BeforeEach
    void setUp() {
        // 创建 JobApiImpl 并注入 mock Mapper
        MapperHolder holder = new MapperHolder();
        holder.jobDefMapper = defMapper;
        holder.jobTodoMapper = todoMapper;
        MapperHolder.INSTANCE = holder;

        jobApi = new JobApiImpl();
        JobApiHolder.INSTANCE = jobApi;
        controller = new JobController();
    }

    @AfterEach
    void tearDown() {
        JobApiHolder.INSTANCE = null;
        JobApiImpl.INSTANCE = null;
        MapperHolder.INSTANCE = null;
    }

    @Test
    void listDefsReturnsAll() {
        JobDef def = new JobDef();
        def.setJobKey("builtin:global:memory.daily");
        def.setScope("global");
        def.setEnabled(1);
        when(defMapper.listByScope("global", 500)).thenReturn(List.of(def));

        List<JobDef> result = controller.listDefs("global");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getJobKey()).isEqualTo("builtin:global:memory.daily");
    }

    @Test
    void triggerInsertsPendingTodo() {
        JobDef def = new JobDef();
        def.setJobKey("builtin:global:memory.daily");
        def.setEnabled(1);
        def.setParamsJson("{}");
        when(defMapper.getByKey("builtin:global:memory.daily")).thenReturn(def);

        ResponseEntity<Map<String, String>> response = controller.trigger(
                Map.of("jobKey", "builtin:global:memory.daily"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).containsKey("todoId");

        ArgumentCaptor<JobTodo> captor = ArgumentCaptor.forClass(JobTodo.class);
        verify(todoMapper).insert(captor.capture());
        JobTodo todo = captor.getValue();
        assertThat(todo.getStatus()).isEqualTo("pending");
        assertThat(todo.getJobKey()).isEqualTo("builtin:global:memory.daily");
        assertThat(todo.getTriggerMode()).isEqualTo("manual");
    }

    @Test
    void killRunningTodo() {
        JobTodo running = new JobTodo();
        running.setId("job_testkill001");
        running.setStatus("running");
        running.setJobKey("builtin:global:memory.daily");
        when(todoMapper.getById("job_testkill001")).thenReturn(running);

        ResponseEntity<Void> response = controller.kill("job_testkill001");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(todoMapper).updateStatus("job_testkill001", "killed");
    }

    @Test
    void triggerReturns404WhenDefDisabled() {
        JobDef def = new JobDef();
        def.setJobKey("builtin:global:memory.daily");
        def.setEnabled(0);
        when(defMapper.getByKey("builtin:global:memory.daily")).thenReturn(def);

        ResponseEntity<Map<String, String>> response = controller.trigger(
                Map.of("jobKey", "builtin:global:memory.daily"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verify(todoMapper, never()).insert(any());
    }
}
