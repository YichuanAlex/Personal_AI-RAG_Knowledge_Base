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
        // TODO: update for new memory API — ScheduleConfig/DailyConfig/LongTermConfig removed
        // New config uses ExtractConfig/ConsolidateConfig/MaintainConfig
        MemoryConfig config = AgentRTProp.INSTANCE.getMemory();
        boolean extractWas = config.getJobs().getExtract().isEnabled();
        boolean maintainWas = config.getJobs().getMaintain().isEnabled();
        try {
            config.getJobs().getExtract().setEnabled(true);
            config.getJobs().getMaintain().setEnabled(true);
            BuiltinJobCatalog catalog = new BuiltinJobCatalog(new JobDefRepository(mapper));
            catalog.registerAll();
            ArgumentCaptor<JobDef> captor = ArgumentCaptor.forClass(JobDef.class);
            verify(mapper, atLeast(1)).upsert(captor.capture());
            assertThat(captor.getAllValues().stream().map(JobDef::getJobKey))
                    .anyMatch(k -> k.contains("memory"));
        } finally {
            config.getJobs().getExtract().setEnabled(extractWas);
            config.getJobs().getMaintain().setEnabled(maintainWas);
        }
    }
}
