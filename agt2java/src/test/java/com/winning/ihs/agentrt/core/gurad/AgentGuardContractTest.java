package com.winning.ihs.agentrt.core.gurad;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentGuardContractTest {

    @Test
    void allGuardsImplementUnifiedInterface() {
        assertThat(AgentGuard.class).isAssignableFrom(PlanTurnGuard.class);
        assertThat(AgentGuard.class).isAssignableFrom(TodoTurnGuard.class);
        assertThat(AgentGuard.class).isAssignableFrom(DbMDTurnGuard.class);
        assertThat(AgentGuard.class).isAssignableFrom(DgSpacePathGuard.class);
        assertThat(AgentGuard.class).isAssignableFrom(OutputGuardSanitizer.class);
        assertThat(AgentGuard.class).isAssignableFrom(ToolGuardrail.class);
        assertThat(AgentGuard.class).isAssignableFrom(BatchPathGuard.class);
    }
}
