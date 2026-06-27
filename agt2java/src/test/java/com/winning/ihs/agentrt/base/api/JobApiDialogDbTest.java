package com.winning.ihs.agentrt.base.api;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobApiDialogDbTest {

    @Mock JobDefMapper defMapper;
    @Mock JobTodoMapper todoMapper;

    private JobApiImpl api;

    @BeforeEach
    void setUp() {
        MapperHolder holder = new MapperHolder();
        holder.jobDefMapper = defMapper;
        holder.jobTodoMapper = todoMapper;
        MapperHolder.INSTANCE = holder;
        api = new JobApiImpl();
    }

    @AfterEach
    void tearDown() {
        JobApiImpl.INSTANCE = null;
        MapperHolder.INSTANCE = null;
    }

    @Test
    void listDialogDefsFiltersBySource() {
        JobDef dialog = dialogDef("dialog:workspace:/tmp/ws:job-a", "workspace:/tmp/ws", "job-a");
        JobDef builtin = new JobDef();
        builtin.setJobKey("builtin:global:memory");
        builtin.setSource("builtin");
        builtin.setScope("global");
        when(defMapper.listByScope(eq("workspace:/tmp/ws"), anyInt())).thenReturn(List.of(dialog, builtin));

        List<JobDef> result = api.listDialogDefs("/tmp/ws");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getJobKey()).isEqualTo("dialog:workspace:/tmp/ws:job-a");
    }

    @Test
    void findLatestTodoUsesAllStatuses() {
        JobTodo older = new JobTodo();
        older.setId("old");
        older.setCreatedAt(1000);
        older.setFinishedAt(2000L);
        older.setStatus("completed");
        JobTodo newer = new JobTodo();
        newer.setId("new");
        newer.setCreatedAt(3000);
        newer.setFinishedAt(4000L);
        newer.setStatus("failed");
        when(todoMapper.listByJobKey("dialog:workspace:/tmp/ws:job-a", 200))
                .thenReturn(List.of(older, newer));

        JobTodo latest = api.findLatestTodo("dialog:workspace:/tmp/ws:job-a");

        assertThat(latest.getId()).isEqualTo("new");
    }

    @Test
    void countFinishedTodosMatchesTerminalStatuses() {
        JobTodo completed = new JobTodo();
        completed.setStatus("completed");
        JobTodo running = new JobTodo();
        running.setStatus("running");
        when(todoMapper.listByJobKey("dialog:workspace:/tmp/ws:job-a", 200))
                .thenReturn(List.of(completed, running));

        assertThat(api.countFinishedTodos("dialog:workspace:/tmp/ws:job-a")).isEqualTo(1);
    }

    private static JobDef dialogDef(String jobKey, String scope, String name) {
        JobDef def = new JobDef();
        def.setJobKey(jobKey);
        def.setSource("dialog");
        def.setScope(scope);
        def.setName(name);
        def.setHandler("prompt.run");
        def.setUpdatedAt(System.currentTimeMillis());
        return def;
    }
}
