package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryWorkspaceScopeTest {

    @Test
    void normalize_globalVariants() {
        assertThat(MemoryWorkspaceScope.normalize(null)).isEqualTo("");
        assertThat(MemoryWorkspaceScope.GLOBAL).isEqualTo("");
    }

    @Test
    void resolveFromAgent_usesDigitalSpaceAgentId() {
        AgentInfo info = new AgentInfo();
        info.setName("display-name");
        Map<String, Object> opts = new LinkedHashMap<>();
        opts.put(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, "repo-agent-id");
        info.setOptions(opts);

        assertThat(MemoryWorkspaceScope.resolveFromAgent(info)).isEqualTo("agent:repo-agent-id");
    }

    @Test
    void resolveFromAgent_fallsBackToName() {
        AgentInfo info = new AgentInfo();
        info.setName("my-agent");
        assertThat(MemoryWorkspaceScope.resolveFromAgent(info)).isEqualTo("agent:my-agent");
    }

    @Test
    void forType_userTypesGoGlobal() {
        assertThat(MemoryWorkspaceScope.forType(MemoryType.PREFERENCE, "agent:x", null))
                .isEqualTo("");
        assertThat(MemoryWorkspaceScope.forType(MemoryType.PROJECT_JOURNAL, "agent:x", "/agents/dir-b/session"))
                .isNotEmpty();
    }

    @Test
    void resolve_extractsAgentDirId() {
        String scope = MemoryWorkspaceScope.resolve("agent-name", "/data/agents/dir-123/sessions/s1");
        assertThat(scope).isEqualTo("agent:dir-123");
    }
}
