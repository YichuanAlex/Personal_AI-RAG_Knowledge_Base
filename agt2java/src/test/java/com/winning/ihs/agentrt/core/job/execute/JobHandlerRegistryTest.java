package com.winning.ihs.agentrt.core.job.execute;

import com.winning.ihs.agentrt.core.job.execute.handler.MemoryDailyJobHandler;
import com.winning.ihs.agentrt.core.job.execute.handler.MemoryLongTermJobHandler;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JobHandlerRegistryTest {

    @Test
    void resolvesMemoryHandlers() {
        JobHandlerRegistry registry = new JobHandlerRegistry(
                List.of(new MemoryDailyJobHandler(), new MemoryLongTermJobHandler()));
        assertThat(registry.get("memory.daily")).isPresent();
        assertThat(registry.get("memory.longTerm")).isPresent();
    }
}
