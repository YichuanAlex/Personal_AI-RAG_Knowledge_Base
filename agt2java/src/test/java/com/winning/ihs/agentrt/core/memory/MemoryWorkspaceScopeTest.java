package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentRegistry;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryWorkspaceScopeTest {

    @Test
    void normalize_globalVariants() {
        assertThat(MemoryWorkspaceScope.normalize(null)).isEqualTo("");
        assertThat(MemoryWorkspaceScope.normalize("global")).isEqualTo("");
        assertThat(MemoryWorkspaceScope.agent("my-agent")).isEqualTo("agent:my-agent");
    }

    @Test
    void resolveFromAgent_usesDigitalSpaceAgentId() {
        AgentInfo info = new AgentInfo();
        info.setName("display-name");
        Map<String, Object> opts = new LinkedHashMap<>();
        opts.put(MemoryWorkspaceScope.OPTION_DIGITAL_SPACE_AGENT_ID, "repo-agent-id");
        info.setOptions(opts);

        assertThat(MemoryWorkspaceScope.resolveFromAgent(info)).isEqualTo("agent:repo-agent-id");
    }

    @Test
    void resolveFromSessionMessages_usesLastAgent() {
        var u1 = MessageCreate.createUserMessage("s1", "hi");
        u1.getInfo().setAgent("agent-a");
        var u2 = MessageCreate.createUserMessage("s1", "again");
        u2.getInfo().setAgent("agent-b");

        AgentInfo b = new AgentInfo();
        b.setName("agent-b");
        b.setOptions(Map.of(MemoryWorkspaceScope.OPTION_DIGITAL_SPACE_AGENT_ID, "dir-b"));
        AgentRegistry.register("agent-b", b);

        String scope = MemoryWorkspaceScope.resolveFromSessionMessages(List.of(u1, u2));
        assertThat(scope).isEqualTo("agent:dir-b");
    }

    @Test
    void scopeForWrite_userTypesGoGlobal() {
        assertThat(MemoryWorkspaceScope.scopeForWrite(MemoryType.USER_PREFERENCE, "agent:x"))
                .isEqualTo("");
        assertThat(MemoryWorkspaceScope.scopeForWrite(MemoryType.PROJECT_FACT, "agent:x"))
                .isEqualTo("agent:x");
    }
}
