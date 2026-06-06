package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.job.definition.JobDefRepository;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobCancelToolTest {

    @Mock JobDefMapper mapper;

    private JobCancelTool tool;

    @BeforeEach
    void setUp() {
        JobToolSupport.setForceEnabled(true);
        tool = new JobCancelTool(new JobDefRepository(mapper));
    }

    @AfterEach
    void tearDown() {
        JobToolSupport.setForceEnabled(null);
        InstanceContext.clear();
    }

    @Test
    void withoutDeleteDefKeepsRow() {
        String jobKey = "dialog:workspace:test:job1";
        when(mapper.getByKey(jobKey)).thenReturn(new JobDef());

        Map<String, Object> result = tool.jobCancel(jobKey, false);

        assertThat(result.get("defDeleted")).isEqualTo(false);
        verify(mapper, never()).deleteByKey(anyString());
        verify(mapper, never()).updateEnabled(anyString(), anyInt(), anyLong());
    }

    @Test
    void resolvesShortTaskNameInWorkspace() {
        InstanceContext.set("/tmp/agent_bundle");
        String jobKey = "dialog:workspace:/tmp/agent_bundle:daily-mini-game";
        JobDef def = new JobDef();
        def.setJobKey(jobKey);
        def.setName("daily-mini-game");
        when(mapper.getByKey("daily-mini-game")).thenReturn(null);
        when(mapper.getByKey(jobKey)).thenReturn(def);
        when(mapper.deleteByKey(jobKey)).thenReturn(1);

        Map<String, Object> result = tool.jobCancel("daily-mini-game", true);

        assertThat(result).doesNotContainKey("error");
        assertThat(result.get("jobKey")).isEqualTo(jobKey);
        assertThat(result.get("defDeleted")).isEqualTo(true);
        verify(mapper).deleteByKey(jobKey);
    }

    @Test
    void deleteDefRemovesRow() {
        String jobKey = "dialog:workspace:test:job1";
        when(mapper.getByKey(jobKey)).thenReturn(new JobDef());
        when(mapper.deleteByKey(jobKey)).thenReturn(1);

        Map<String, Object> result = tool.jobCancel(jobKey, true);

        assertThat(result.get("defDeleted")).isEqualTo(true);
        verify(mapper).deleteByKey(jobKey);
        verify(mapper, never()).updateEnabled(anyString(), anyInt(), anyLong());
    }
}
