package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.core.resource.ResourceRoot;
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

    @BeforeEach
    void setUp() {
        service = new CliToolService();
    }

    @Test
    void refreshBuildsCallbacksFromRoots() throws Exception {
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

        service.refresh(List.of(new ResourceRoot(systemRoot, 0, "system")));

        assertThat(service.getToolCount()).isEqualTo(1);
        List<ToolCallback> callbacks = service.getToolCallbacks();
        assertThat(callbacks).hasSize(1);
        assertThat(callbacks.get(0).getToolDefinition().name()).isEqualTo("demo_tool");
        assertThat(service.findByExposeAs("demo_tool")).isPresent();
    }
}
