package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.base.api.JobApi;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobCancelToolTest {

    @Mock JobApi jobApi;

    private JobCancelTool tool;

    @BeforeEach
    void setUp() {
        JobToolSupport.setForceEnabled(true);
        JobApiHolder.INSTANCE = jobApi;
        tool = new JobCancelTool();
    }

    @AfterEach
    void tearDown() {
        JobToolSupport.setForceEnabled(null);
        JobApiHolder.INSTANCE = null;
        InstanceContext.clear();
    }

    @Test
    void withoutDeleteDefKeepsRow() {
        String jobKey = "dialog:workspace:test:job1";
        when(jobApi.getByKey(jobKey)).thenReturn(new JobDef());
        when(jobApi.listTodosByJobKey(jobKey)).thenReturn(Collections.emptyList());
        when(jobApi.listRunningTodos()).thenReturn(Collections.emptyList());

        Map<String, Object> result = tool.jobCancel(jobKey, false);

        assertThat(result.get("defDeleted")).isEqualTo(false);
        verify(jobApi, never()).removeDef(anyString());
    }

    @Test
    void resolvesShortTaskNameInWorkspace() {
        InstanceContext.set("/tmp/agent_bundle");
        String jobKey = "dialog:workspace:/tmp/agent_bundle:daily-mini-game";
        JobDef def = new JobDef();
        def.setJobKey(jobKey);
        def.setName("daily-mini-game");
        when(jobApi.getByKey("daily-mini-game")).thenReturn(null);
        when(jobApi.getByKey(jobKey)).thenReturn(def);
        when(jobApi.removeDef(jobKey)).thenReturn(true);
        when(jobApi.listTodosByJobKey(jobKey)).thenReturn(Collections.emptyList());
        when(jobApi.listRunningTodos()).thenReturn(Collections.emptyList());

        Map<String, Object> result = tool.jobCancel("daily-mini-game", true);

        assertThat(result).doesNotContainKey("error");
        assertThat(result.get("jobKey")).isEqualTo(jobKey);
        assertThat(result.get("defDeleted")).isEqualTo(true);
        verify(jobApi).removeDef(jobKey);
    }

    @Test
    void deleteDefRemovesRow() {
        String jobKey = "dialog:workspace:test:job1";
        when(jobApi.getByKey(jobKey)).thenReturn(new JobDef());
        when(jobApi.removeDef(jobKey)).thenReturn(true);
        when(jobApi.listTodosByJobKey(jobKey)).thenReturn(Collections.emptyList());
        when(jobApi.listRunningTodos()).thenReturn(Collections.emptyList());

        Map<String, Object> result = tool.jobCancel(jobKey, true);

        assertThat(result.get("defDeleted")).isEqualTo(true);
        verify(jobApi).removeDef(jobKey);
    }
}
