package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CliToolServiceTest {

    @TempDir
    Path tempDir;

    private CliToolService service;
    private BundleScopeService scopeService;

    @BeforeEach
    void setUp() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot(".");
        props.getDgSpace().getSystem().setLocal("system");
        props.getDgSpace().getSystem().setUrl(null);

        Path systemRoot = tempDir.resolve("system");
        Path pkg = systemRoot.resolve("tools/demo_tool");
        Files.createDirectories(pkg);
        Files.writeString(pkg.resolve("tool.yaml"), """
                apiVersion: agentrt.tool/v1
                kind: cli-package
                package: demo_tool
                status: active
                cli:
                  entryPoint: bin/demo-cli
                  commands:
                    run: [run, "{code}", "--json", "{args}", "--json-output"]
                expose:
                  prefix: demo_
                tools:
                  - code: ping
                    expose_as: demo_tool
                    description: demo
                    input_schema:
                      type: object
                      properties: {}
                """);

        scopeService = new BundleScopeService();
        service = new CliToolService(scopeService);
        scopeService.getCurrentBundle();
    }

    @AfterEach
    void tearDown() {
        scopeService.invalidateAll();
    }

    @Test
    void loadsCallbacksFromCurrentScope() {
        assertThat(service.getToolCount()).isEqualTo(1);
        List<ToolCallback> callbacks = service.getToolCallbacks();
        assertThat(callbacks).hasSize(1);
        assertThat(callbacks.get(0).getToolDefinition().name()).isEqualTo("demo_tool");
        assertThat(service.findByExposeAs("demo_tool")).isPresent();
    }
}
