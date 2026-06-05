package com.winning.ihs.agentrt.core.digitalspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpaceScannerTest {

    @TempDir
    Path tempDir;

    @Test
    void scansDotAgentConfigWithCustomFileName() throws IOException {
        Path agentsRoot = tempDir.resolve("agents");
        Path agentDir = agentsRoot.resolve("agent_mdt");
        Files.createDirectories(agentDir.resolve(".agent"));
        Files.writeString(agentDir.resolve(".agent/coordinator.md"), """
            ---
            description: MDT coordinator
            display_name: MDT智能体
            mode: primary
            ---
            prompt body
            """);

        List<Path> configs = AgentSpaceScanner.listAgentConfigFiles(agentsRoot);
        assertThat(configs).containsExactly(agentDir.resolve(".agent/coordinator.md"));
        assertThat(AgentSpaceScanner.agentIdFromConfigPath(configs.get(0))).isEqualTo("agent_mdt");
        assertThat(AgentSpaceScanner.agentNameFromConfigPath(configs.get(0))).isEqualTo("coordinator");
    }

    @Test
    void scansAgentDirsWithDotAgentConfig() throws IOException {
        Path agentsRoot = tempDir.resolve("agents");
        Path agentDir = agentsRoot.resolve("agent_mdt");
        Files.createDirectories(agentDir.resolve(".agent"));
        Files.writeString(agentDir.resolve(".agent/agent_mdt.md"), """
            ---
            description: test
            ---
            prompt body
            """);

        List<Path> configs = AgentSpaceScanner.listAgentConfigFiles(agentsRoot);
        assertThat(configs).containsExactly(agentDir.resolve(".agent/agent_mdt.md"));
        assertThat(AgentSpaceScanner.agentIdFromConfigPath(configs.get(0))).isEqualTo("agent_mdt");
    }

    @Test
    void fallsBackToLegacyConfigAtAgentRoot() throws IOException {
        Path agentsRoot = tempDir.resolve("agents");
        Path agentDir = agentsRoot.resolve("agent_legacy");
        Files.createDirectories(agentDir);
        Files.writeString(agentDir.resolve("agent_legacy.md"), """
            ---
            description: legacy
            ---
            """);

        List<Path> configs = AgentSpaceScanner.listAgentConfigFiles(agentsRoot);
        assertThat(configs).containsExactly(agentDir.resolve("agent_legacy.md"));
    }

    @Test
    void prefersDotAgentConfigOverLegacy() throws IOException {
        Path agentsRoot = tempDir.resolve("agents");
        Path agentDir = agentsRoot.resolve("agent_both");
        Files.createDirectories(agentDir.resolve(".agent"));
        Files.writeString(agentDir.resolve(".agent/agent_both.md"), """
            ---
            description: primary
            ---
            """);
        Files.writeString(agentDir.resolve("agent_both.md"), """
            ---
            description: legacy
            ---
            """);

        List<Path> configs = AgentSpaceScanner.listAgentConfigFiles(agentsRoot);
        assertThat(configs).containsExactly(agentDir.resolve(".agent/agent_both.md"));
    }

    @Test
    void skipsHiddenAndResourceDirs() throws IOException {
        Path agentsRoot = tempDir.resolve("agents");
        Files.createDirectories(agentsRoot.resolve("skills"));
        Files.createDirectories(agentsRoot.resolve(".git"));
        assertThat(AgentSpaceScanner.listAgentConfigFiles(agentsRoot)).isEmpty();
    }

    @Test
    void returnsEmptyWhenAgentsRootMissing() throws IOException {
        Path agentsRoot = tempDir.resolve("missing");
        assertThat(AgentSpaceScanner.listAgentConfigFiles(agentsRoot)).isEmpty();
    }

    @Test
    void genericAgentMdUsesDirectoryIdAsRuntimeName() throws IOException {
        Path agentsRoot = tempDir.resolve("agents");
        for (String id : List.of("mdtms", "emrqc")) {
            Path agentDir = agentsRoot.resolve(id);
            Files.createDirectories(agentDir.resolve(".agent"));
            Files.writeString(agentDir.resolve(".agent/agent.md"), """
                ---
                display_name: %s
                ---
                body
                """.formatted(id));
        }

        List<Path> configs = AgentSpaceScanner.listAgentConfigFiles(agentsRoot);
        assertThat(configs).hasSize(2);
        assertThat(configs.stream().map(AgentSpaceScanner::agentNameFromConfigPath).toList())
                .containsExactlyInAnyOrder("mdtms", "emrqc");
    }
}
