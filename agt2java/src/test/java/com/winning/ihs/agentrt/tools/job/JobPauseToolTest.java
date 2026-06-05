package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.job.def.JobDefRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobPauseToolTest {

    @Mock JobDefMapper mapper;

    private JobPauseTool tool;

    @BeforeEach
    void setUp() {
        JobToolSupport.setForceEnabled(true);
        tool = new JobPauseTool(new JobDefRepository(mapper));
    }

    @AfterEach
    void tearDown() {
        JobToolSupport.setForceEnabled(null);
    }

    @Test
    void setsEnabledFalse() {
        String jobKey = "dialog:workspace:test:daily";
        JobDef existing = new JobDef();
        existing.setJobKey(jobKey);
        existing.setEnabled(1);
        when(mapper.getByKey(jobKey)).thenReturn(existing);

        Map<String, Object> result = tool.jobPause(jobKey);

        assertThat(result).doesNotContainKey("error");
        assertThat(result.get("enabled")).isEqualTo(false);
        verify(mapper).updateEnabled(eq(jobKey), eq(0), anyLong());
    }
}
