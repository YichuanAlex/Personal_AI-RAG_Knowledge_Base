package com.winning.ihs.agentrt.tools.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CliToolManifestParserTest {

    @TempDir
    Path tempDir;

    @Test
    void skipsUnsupportedNodeScriptTool() throws Exception {
        Path pkg = tempDir.resolve("medical_evidence_locate");
        Files.createDirectories(pkg);
        Files.writeString(pkg.resolve("tool.yaml"), """
                apiVersion: agentrt.tool/v1
                kind: tool
                tool_code: medical_evidence_locate
                expose_as: medical_evidence_locate
                display_name: 质控证据定位
                description: 定位证据
                permission: R
                input_schema:
                  type: object
                  properties:
                    bodyText:
                      type: string
                runtime:
                  type: node-script
                  script: ./scripts/run.js
                timeoutMs: 30000
                """);

        List<CliToolEntry> entries = CliToolManifestParser.parseFile(pkg.resolve("tool.yaml"), "agents-emrqc", 10);

        assertThat(entries).isEmpty();
    }

    @Test
    void parsesV1CliPackage() throws Exception {
        Path pkg = tempDir.resolve("mail");
        Files.createDirectories(pkg);
        Files.writeString(pkg.resolve("tool.yaml"), """
                apiVersion: agentrt.tool/v1
                kind: cli-package
                package: mail
                status: active
                timeoutMs: 120000
                cli:
                  entryPoint: mail-cli
                  runTemplate: [run, "{code}", "--json", "{args}", "--json-output"]
                expose:
                  prefix: mail_
                tools:
                  - code: read_email
                    expose_as: mail_read_email
                    display_name: 读邮件
                    description: 读取邮件
                    permission: R
                    input_schema:
                      type: object
                      properties:
                        id:
                          type: string
                """);

        List<CliToolEntry> entries = CliToolManifestParser.parseFile(pkg.resolve("tool.yaml"), "system", 0);

        assertThat(entries).hasSize(1);
        CliToolEntry e = entries.get(0);
        assertThat(e.exposeAs()).isEqualTo("mail_read_email");
        assertThat(e.packageCode()).isEqualTo("mail");
        assertThat(e.entryPoint()).isEqualTo("mail-cli");
        assertThat(e.runtimeKind()).isEqualTo(CliToolRuntimeKind.CLI_SUBCOMMAND);
        assertThat(e.runCommandTemplate()).contains("{code}");
    }

    @Test
    void parsesLegacyShellScriptTool() throws Exception {
        Path pkg = tempDir.resolve("legacy_tool");
        Files.createDirectories(pkg);
        Files.writeString(pkg.resolve("tool.yaml"), """
                kind: tool
                tool_code: legacy_script
                tool_name: Legacy
                tool_desc: legacy desc
                input_schema:
                  type: object
                  properties:
                    q:
                      type: string
                config:
                  timeout: 15000
                  permission: W
                  runtimeEnv: 3
                  scriptPath: ./scripts/legacy.sh
                """);

        List<CliToolEntry> entries = CliToolManifestParser.parseFile(pkg.resolve("tool.yaml"), "agents-x", 5);

        assertThat(entries).hasSize(1);
        CliToolEntry e = entries.get(0);
        assertThat(e.exposeAs()).isEqualTo("legacy_script");
        assertThat(e.runtimeKind()).isEqualTo(CliToolRuntimeKind.SHELL_SCRIPT);
        assertThat(e.permission()).isEqualTo("W");
        assertThat(e.timeoutMs()).isEqualTo(15_000L);
    }

    @Test
    void skipsLegacyJsScriptTool() throws Exception {
        Path pkg = tempDir.resolve("legacy_js");
        Files.createDirectories(pkg);
        Files.writeString(pkg.resolve("tool.yaml"), """
                kind: tool
                tool_code: legacy_script
                tool_name: Legacy
                tool_desc: legacy desc
                input_schema:
                  type: object
                  properties:
                    q:
                      type: string
                config:
                  timeout: 15000
                  permission: W
                  runtimeEnv: 3
                  scriptPath: ./scripts/legacy.js
                """);

        List<CliToolEntry> entries = CliToolManifestParser.parseFile(pkg.resolve("tool.yaml"), "agents-x", 5);

        assertThat(entries).isEmpty();
    }

    @Test
    void mapRuntimeType_handlesSupportedKinds() {
        assertThat(CliToolManifestParser.mapRuntimeType("node-script")).isNull();
        assertThat(CliToolManifestParser.mapRuntimeType("python")).isNull();
        assertThat(CliToolManifestParser.mapRuntimeType("shell")).isEqualTo(CliToolRuntimeKind.SHELL_SCRIPT);
        assertThat(CliToolManifestParser.mapRuntimeType("cli-subcommand")).isEqualTo(CliToolRuntimeKind.CLI_SUBCOMMAND);
    }
}
