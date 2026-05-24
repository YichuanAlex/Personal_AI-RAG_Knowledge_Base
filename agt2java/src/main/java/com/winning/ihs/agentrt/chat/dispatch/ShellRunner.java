package com.winning.ihs.agentrt.chat.dispatch;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Shell runner — mirrors TS session/prompt/run/ShellRunner.ts 1:1.
 *
 * TS ShellRunner manages shell process lifecycle:
 * 1. Spawn subprocess (bash/sh) in working directory
 * 2. Capture stdout and stderr
 * 3. Handle timeouts and process termination
 * 4. Return combined output
 *
 * Java adaptation: uses ProcessBuilder for subprocess execution.
 * WebPtyService handles persistent terminal sessions; ShellRunner
 * handles one-shot command execution.
 */
public class ShellRunner {

    /** Shell 命令默认超时时间（毫秒）— 对应 TS 默认值 */
    private static final long DEFAULT_TIMEOUT_MS = 30000;

    /**
     * Run a shell command — mirrors TS ShellRunner.run(command, workingDirectory).
     *
     * @param command         The shell command to execute
     * @param workingDirectory The working directory (null = current directory)
     * @return The command output (stdout + stderr combined)
     */
    public static String run(String command, String workingDirectory) {
        return run(command, workingDirectory, DEFAULT_TIMEOUT_MS);
    }

    /**
     * Run a shell command with timeout — mirrors TS ShellRunner.run with timeout.
     *
     * @param command         The shell command to execute
     * @param workingDirectory The working directory
     * @param timeoutMs       Timeout in milliseconds
     * @return The command output
     */
    public static String run(String command, String workingDirectory, long timeoutMs) {
        try {
            ProcessBuilder pb = new ProcessBuilder("bash", "-c", command);
            pb.redirectErrorStream(true); // Combine stdout + stderr — mirrors TS

            if (workingDirectory != null) {
                pb.directory(Path.of(workingDirectory).toFile());
            }

            Process process = pb.start();

            // Read output — mirrors TS stdout/stderr capture
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            // Wait with timeout — mirrors TS timeout handling
            boolean completed = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!completed) {
                process.destroyForcibly();
                return output.toString() + "\n[Command timed out after " + timeoutMs + "ms]";
            }

            int exitCode = process.exitValue();
            if (exitCode != 0) {
                output.append("\n[Exit code: " + exitCode + "]");
            }

            return output.toString();
        } catch (IOException | InterruptedException e) {
            return "[Shell error: " + e.getMessage() + "]";
        }
    }
}