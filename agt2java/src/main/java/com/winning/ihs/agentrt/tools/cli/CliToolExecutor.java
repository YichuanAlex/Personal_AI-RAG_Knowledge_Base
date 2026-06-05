package com.winning.ihs.agentrt.tools.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 执行 CLI 子命令或本地脚本，解析统一 JSON 信封。 */
public final class CliToolExecutor {

    private static final Logger log = LoggerFactory.getLogger(CliToolExecutor.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private CliToolExecutor() {}

    static String execute(CliToolEntry entry, Map<String, Object> args) {
        try {
            return switch (entry.runtimeKind()) {
                case CLI_SUBCOMMAND -> runCliSubcommand(entry, args);
                case NODE_SCRIPT -> runScript(entry, List.of("node", resolveScript(entry)), args);
                case PYTHON_SCRIPT -> runScript(entry, List.of("python3", resolveScript(entry)), args);
                case SHELL_SCRIPT -> runScript(entry, List.of("bash", resolveScript(entry)), args);
            };
        } catch (Exception e) {
            log.error("CLI tool {} failed: {}", entry.exposeAs(), e.getMessage());
            return formatError(e.getMessage());
        }
    }

    static String fetchHelp(CliToolEntry entry, boolean toolLevel) {
        if (entry.runtimeKind() != CliToolRuntimeKind.CLI_SUBCOMMAND || entry.entryPoint() == null) {
            return "Help not available for " + entry.exposeAs() + " (non-CLI runtime). "
                    + "See tool description and input_schema.";
        }
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add(entry.entryPoint());
            if (toolLevel && entry.toolCode() != null && !entry.toolCode().isBlank()) {
                cmd.add("run");
                cmd.add(entry.toolCode());
                cmd.add("--help");
            } else {
                cmd.add("--help");
            }
            ProcessBuilder pb = new ProcessBuilder(cmd);
            if (entry.packageDir() != null) {
                pb.directory(entry.packageDir().toFile());
            }
            pb.redirectErrorStream(true);
            Process process = pb.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            boolean finished = process.waitFor(Math.min(entry.timeoutMs(), 30_000L), TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                return "Help command timed out for " + entry.exposeAs();
            }
            return output.isBlank() ? "No help output for " + entry.exposeAs() : output;
        } catch (Exception e) {
            return "Failed to fetch help for " + entry.exposeAs() + ": " + e.getMessage();
        }
    }

    private static String runCliSubcommand(CliToolEntry entry, Map<String, Object> args) throws Exception {
        String argsJson = JSON.writeValueAsString(args != null ? args : Map.of());
        List<String> cmd = buildRunCommand(entry, argsJson);
        return runProcess(entry, cmd, null);
    }

    private static String runScript(CliToolEntry entry, List<String> command, Map<String, Object> args) throws Exception {
        String argsJson = JSON.writeValueAsString(args != null ? args : Map.of());
        return runProcess(entry, command, argsJson);
    }

    private static List<String> buildRunCommand(CliToolEntry entry, String argsJson) {
        List<String> cmd = new ArrayList<>();
        cmd.add(entry.entryPoint());
        for (String token : entry.runCommandTemplate()) {
            if ("{code}".equals(token)) {
                cmd.add(entry.toolCode());
            } else if ("{args}".equals(token)) {
                cmd.add(argsJson);
            } else {
                cmd.add(token);
            }
        }
        return cmd;
    }

    private static String runProcess(CliToolEntry entry, List<String> command, String stdinJson) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command);
        if (entry.packageDir() != null && Files.isDirectory(entry.packageDir())) {
            pb.directory(entry.packageDir().toFile());
        }
        pb.redirectErrorStream(true);
        Process process = pb.start();
        if (stdinJson != null) {
            process.getOutputStream().write(stdinJson.getBytes(StandardCharsets.UTF_8));
        }
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = process.waitFor(entry.timeoutMs(), TimeUnit.MILLISECONDS);
        if (!finished) {
            process.destroyForcibly();
            return formatError("Command timed out after " + entry.timeoutMs() + "ms");
        }
        return normalizeEnvelope(output, process.exitValue());
    }

    static String normalizeEnvelope(String output, int exitCode) {
        String trimmed = output == null ? "" : output.trim();
        if (!trimmed.isEmpty()) {
            try {
                JsonNode node = JSON.readTree(trimmed);
                if (node.isObject()) {
                    if (node.has("result") && !node.has("data")) {
                        return trimmed.replaceFirst("\"result\"", "\"data\"");
                    }
                    return trimmed;
                }
            } catch (Exception ignored) {
                // fall through
            }
        }
        if (exitCode != 0) {
            return formatError(trimmed.isBlank() ? ("exit code " + exitCode) : trimmed);
        }
        try {
            return JSON.writeValueAsString(Map.of("success", true, "data", trimmed));
        } catch (Exception e) {
            return formatError(trimmed);
        }
    }

    private static String resolveScript(CliToolEntry entry) {
        Path base = entry.packageDir();
        String rel = entry.scriptRelativePath();
        if (rel == null || rel.isBlank()) {
            throw new IllegalStateException("script path missing for " + entry.exposeAs());
        }
        Path script = base.resolve(rel.replaceFirst("^\\./", "")).normalize();
        if (!script.startsWith(base.normalize())) {
            throw new SecurityException("Script escapes package dir: " + rel);
        }
        if (!Files.isRegularFile(script)) {
            throw new IllegalStateException("Script not found: " + script);
        }
        return script.toString();
    }

    private static String formatError(String message) {
        try {
            return JSON.writeValueAsString(Map.of("success", false, "error", message != null ? message : "unknown error"));
        } catch (Exception e) {
            return "{\"success\":false,\"error\":\"serialization failed\"}";
        }
    }
}
