package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.core.resource.ResourceRoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CliToolScannerTest {

    @TempDir
    Path tempDir;

    @Test
    void scansSystemAgentAndDoppelResourceTools() throws Exception {
        Path systemRoot = tempDir.resolve("system");
        writeScriptTool(systemRoot.resolve("tools/emrqc_script"), "sys_script", "system-script");

        Path agentRoot = tempDir.resolve("agents/emrqc/.agent");
        writeScriptTool(agentRoot.resolve("tools/agent_script"), "agent_script", "agent-only");

        Path doppelRoot = tempDir.resolve("doppel/admin/resource");
        writeScriptTool(doppelRoot.resolve("tools/shared_script"), "shared_script", "doppel-shared");

        List<ResourceRoot> roots = List.of(
                new ResourceRoot(systemRoot, 0, "system"),
                new ResourceRoot(agentRoot, 10, "agents-emrqc"),
                new ResourceRoot(doppelRoot, 20, "doppel-user-admin"));

        List<CliToolEntry> entries = CliToolScanner.scanAll(roots, List.of());

        assertThat(entries).extracting(CliToolEntry::exposeAs)
                .containsExactlyInAnyOrder("system-script", "agent-only", "doppel-shared");
        assertThat(entries).filteredOn(e -> "doppel-shared".equals(e.exposeAs()))
                .singleElement()
                .satisfies(e -> assertThat(e.sourceId()).isEqualTo("doppel-user-admin"));
    }

    @Test
    void dedupesByExposeAsKeepingFirst() {
        CliToolEntry first = entry("mail_read", "system", 0);
        CliToolEntry second = entry("mail_read", "doppel-user-admin", 20);

        List<CliToolEntry> deduped = CliToolScanner.dedupeByExposeAs(List.of(first, second));

        assertThat(deduped).hasSize(1);
        assertThat(deduped.get(0).sourceId()).isEqualTo("system");
    }

    @Test
    void scansNestedResourceToolsUnderDoppelAvatar() throws Exception {
        Path avatarRoot = tempDir.resolve("doppel/admin/avatar1/.agent");
        writeScriptTool(avatarRoot.resolve("tools/avatar_script"), "avatar_script", "avatar-tool");

        List<CliToolEntry> entries = CliToolScanner.scanResourceRoot(avatarRoot, "doppel-admin-avatar1", 15);

        assertThat(entries).extracting(CliToolEntry::exposeAs).containsExactly("avatar-tool");
    }

    private static void writeScriptTool(Path pkg, String toolCode, String exposeAs) throws Exception {
        Files.createDirectories(pkg);
        Files.writeString(pkg.resolve("tool.yaml"), """
                apiVersion: agentrt.tool/v1
                kind: cli-package
                package: %s
                status: active
                cli:
                  entryPoint: bin/%s-cli
                  commands:
                    run: [run, "{code}", "--json", "{args}", "--json-output"]
                expose:
                  prefix: %s_
                tools:
                  - code: run
                    expose_as: %s
                    description: test
                    input_schema:
                      type: object
                      properties: {}
                """.formatted(toolCode, toolCode, toolCode, exposeAs));
    }

    private static CliToolEntry entry(String exposeAs, String sourceId, int priority) {
        return new CliToolEntry(
                exposeAs, "mail", "read", "Read", "desc", "R",
                "{\"type\":\"object\"}", Path.of("/tmp/mail"), "mail-cli",
                List.of("run"), CliToolRuntimeKind.CLI_SUBCOMMAND, null,
                30_000L, sourceId, priority);
    }
}
