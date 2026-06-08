package com.winning.ihs.agentrt.tools.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
    * 通过 {@code entryPoint list --json} 动态发现 CLI 子工具（tool.yaml discovery 扩展预留）
 */
public final class CliToolDiscoverer {

    private static final Logger log = LoggerFactory.getLogger(CliToolDiscoverer.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private CliToolDiscoverer() {}

    static List<CliToolEntry> discoverFromCliList(Path packageDir, String packageCode, String entryPoint,
                                                    String prefix, String sourceId, int priority) {
        try {
            ProcessBuilder pb = new ProcessBuilder(entryPoint, "list", "--json");
            if (packageDir != null) {
                pb.directory(packageDir.toFile());
            }
            pb.redirectErrorStream(true);
            Process process = pb.start();
            String output = new String(process.getInputStream().readAllBytes());
            boolean finished = process.waitFor(15, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                log.warn("CLI list timed out for {} in {}", entryPoint, packageDir);
                return List.of();
            }
            if (process.exitValue() != 0) {
                log.warn("CLI list failed for {}: exit {}", entryPoint, process.exitValue());
                return List.of();
            }
            return parseListJson(output, packageDir, packageCode, entryPoint, prefix, sourceId, priority);
        } catch (Exception e) {
            log.warn("CLI list discovery failed for {} @ {}: {}", entryPoint, packageDir, e.getMessage());
            return List.of();
        }
    }

    static List<CliToolEntry> parseListJson(String output, Path packageDir, String packageCode,
                                            String entryPoint, String prefix, String sourceId, int priority) {
        try {
            JsonNode root = JSON.readTree(output);
            JsonNode data = root.path("data");
            if (!data.isObject()) {
                data = root;
            }
            JsonNode tools = data.path("tools");
            if (!tools.isArray()) {
                return List.of();
            }
            List<CliToolEntry> entries = new ArrayList<>();
            List<String> runTemplate = List.of("run", "{code}", "--json", "{args}", "--json-output");
            for (JsonNode tool : tools) {
                String code = tool.asText();
                if (code == null || code.isBlank()) {
                    continue;
                }
                String exposeAs = prefix + code;
                entries.add(new CliToolEntry(
                        exposeAs,
                        packageCode,
                        code,
                        code,
                        "CLI tool " + code + " from package " + packageCode,
                        "R",
                        "{\"type\":\"object\",\"properties\":{}}",
                        packageDir,
                        entryPoint,
                        runTemplate,
                        CliToolRuntimeKind.CLI_SUBCOMMAND,
                        null,
                        120_000L,
                        sourceId,
                        priority));
            }
            return entries;
        } catch (Exception e) {
            log.warn("Failed to parse CLI list JSON: {}", e.getMessage());
            return List.of();
        }
    }
}
