package com.winning.ihs.agentrt.job.definition;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobDefRepositoryTest {

    @Mock JobDefMapper mapper;

    @Test
    void upsertInsertsThenUpdates() {
        JobDefRepository repo = new JobDefRepository(mapper);
        JobDef def = new JobDef();
        def.setJobKey("builtin:global:memory.daily");
        def.setSource("builtin");
        repo.upsert(def);
        repo.upsert(def);
        verify(mapper, times(2)).upsert(def);
        assertThat(def.getCreatedAt()).isGreaterThan(0);
        assertThat(def.getUpdatedAt()).isGreaterThan(0);
    }
}
