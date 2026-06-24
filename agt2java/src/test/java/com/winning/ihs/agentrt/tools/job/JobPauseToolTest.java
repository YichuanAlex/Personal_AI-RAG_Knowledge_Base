package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.base.api.JobApi;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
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
class JobPauseToolTest {

    @Mock JobApi jobApi;

    private JobPauseTool tool;

    @BeforeEach
    void setUp() {
        JobToolSupport.setForceEnabled(true);
        JobApiHolder.INSTANCE = jobApi;
        tool = new JobPauseTool();
    }

    @AfterEach
    void tearDown() {
        JobToolSupport.setForceEnabled(null);
        JobApiHolder.INSTANCE = null;
    }

    @Test
    void setsEnabledFalse() {
        String jobKey = "dialog:workspace:test:daily";
        JobDef existing = new JobDef();
        existing.setJobKey(jobKey);
        existing.setEnabled(1);
        when(jobApi.getByKey(jobKey)).thenReturn(existing);
        when(jobApi.enableDef(jobKey, false)).thenReturn(true);

        Map<String, Object> result = tool.jobPause(jobKey);

        assertThat(result).doesNotContainKey("error");
        assertThat(result.get("enabled")).isEqualTo(false);
        verify(jobApi).enableDef(jobKey, false);
    }
}
