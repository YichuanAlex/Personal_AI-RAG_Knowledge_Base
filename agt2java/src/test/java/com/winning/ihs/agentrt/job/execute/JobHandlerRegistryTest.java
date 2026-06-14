package com.winning.ihs.agentrt.job.execute;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JobHandlerRegistryTest {

    @Test
    void resolvesHandlers() {
        // TODO: update for new memory API — MemoryDailyJobHandler/MemoryLongTermJobHandler removed
        // Using stub handlers to test registry mechanics
        JobHandlerRegistry registry = new JobHandlerRegistry(
                List.of(
                    new JobHandler() {
                        public String handlerName() { return "memory.extract"; }
                        public JobResult execute(ExecutionContext ctx) { return JobResult.success("ok"); }
                    },
                    new JobHandler() {
                        public String handlerName() { return "memory.maintain"; }
                        public JobResult execute(ExecutionContext ctx) { return JobResult.success("ok"); }
                    }
                ));
        assertThat(registry.get("memory.extract")).isPresent();
        assertThat(registry.get("memory.maintain")).isPresent();
    }
}
