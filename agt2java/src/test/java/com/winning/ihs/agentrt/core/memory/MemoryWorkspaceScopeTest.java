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

    @Test
    void resolve_stripsDgSpacePrefix_macPath() {
        // Mac 绝对路径 → 剥离到 dgspace 内部 → 取最后一段
        String scope = MemoryWorkspaceScope.resolve(null,
            "/Users/admin/Documents/agentrt/agentrt/dgspace/wspace");
        assertThat(scope).isEqualTo("wspace:wspace");
    }

    @Test
    void resolve_stripsDgSpacePrefix_windowsPath() {
        // Windows 绝对路径 → 反斜杠自动转换 → 剥离到 dgspace 内部
        String scope = MemoryWorkspaceScope.resolve(null,
            "F:\\2026\\mdt\\ihs_agtjava\\dgspace\\wspace");
        assertThat(scope).isEqualTo("wspace:wspace");
    }

    @Test
    void resolve_stripsDgSpacePrefix_linuxPath() {
        // Linux 绝对路径 → 剥离到 dgspace 内部
        String scope = MemoryWorkspaceScope.resolve(null,
            "/home/lps/workspace/project/ihs_mdt2/mdt-ai-platform/dgspace");
        assertThat(scope).isEqualTo("");  // dgspace 本身无子目录 → fallback
    }

    @Test
    void resolve_dgSpace_agentsPath() {
        // dgspace 内的 agents 子路径 → 走优先级2 (agent 目录)
        String scope = MemoryWorkspaceScope.resolve(null,
            "/Users/kami/workspace/ihs_agtjava/dgspace/agents/mdtms");
        assertThat(scope).isEqualTo("agent:mdtms");
    }

    @Test
    void resolve_dgSpace_agentsPath_windows() {
        String scope = MemoryWorkspaceScope.resolve(null,
            "F:\\2026\\mdt\\ihs_agtjava\\dgspace\\agents\\mdtms");
        assertThat(scope).isEqualTo("agent:mdtms");
    }

    @Test
    void resolve_differentMachinesSameProject_sameScope() {
        // 不同机器路径，但 dgspace 内部路径一致 → scope 应相同
        String mac = MemoryWorkspaceScope.resolve(null,
            "/Users/admin/Documents/agentrt/dgspace/wspace");
        String win = MemoryWorkspaceScope.resolve(null,
            "F:\\2026\\mdt\\ihs_agtjava\\dgspace\\wspace");
        assertThat(mac).isEqualTo(win);
    }
}
