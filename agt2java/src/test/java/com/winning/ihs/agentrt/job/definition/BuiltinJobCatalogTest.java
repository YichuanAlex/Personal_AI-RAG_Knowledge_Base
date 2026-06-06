package com.winning.ihs.agentrt.job.definition;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BuiltinJobCatalogTest {

    @Mock JobDefMapper mapper;

    @Test
    void registersMemoryDefsFromConfig() {
        MemoryConfig.ScheduleConfig schedule = AgentRTProp.INSTANCE.getMemory().getSchedule();
        boolean dailyWas = schedule.getDaily().isEnabled();
        boolean longWas = schedule.getLongTerm().isEnabled();
        try {
            schedule.getDaily().setEnabled(true);
            schedule.getLongTerm().setEnabled(true);
            BuiltinJobCatalog catalog = new BuiltinJobCatalog(new JobDefRepository(mapper));
            catalog.registerAll();
            ArgumentCaptor<JobDef> captor = ArgumentCaptor.forClass(JobDef.class);
            verify(mapper, atLeast(2)).upsert(captor.capture());
            assertThat(captor.getAllValues().stream().map(JobDef::getJobKey))
                    .anyMatch(k -> k.contains("memory.daily"));
            assertThat(captor.getAllValues().stream().map(JobDef::getJobKey))
                    .anyMatch(k -> k.contains("memory.longTerm"));
        } finally {
            schedule.getDaily().setEnabled(dailyWas);
            schedule.getLongTerm().setEnabled(longWas);
        }
    }
}
