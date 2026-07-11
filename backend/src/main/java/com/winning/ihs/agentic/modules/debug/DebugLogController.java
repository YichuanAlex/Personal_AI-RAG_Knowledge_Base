package com.winning.ihs.agentic.modules.debug;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.*;
import java.nio.charset.MalformedInputException;
import java.nio.file.*;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/debug")
@ConditionalOnProperty(prefix = "agentic.debug.logs", name = "enabled", havingValue = "true", matchIfMissing = false)
public class DebugLogController {

    @GetMapping(value = "/logs", produces = "text/plain;charset=UTF-8")
    public String getBackendLogs(
            @RequestParam(defaultValue = "100") int lines,
            @RequestParam(defaultValue = "backend") String source
    ) {
        try {
            Path logFile = getLogFile(source);
            if (logFile == null || !Files.exists(logFile)) {
                return "No log found for source: " + source;
            }

            List<String> allLines = readLogLines(logFile).stream()
                    .filter(line -> !isNoise(line))
                    .toList();
            int start = Math.max(0, allLines.size() - lines);
            return String.join("\n", allLines.subList(start, allLines.size()));
        } catch (Exception e) {
            log.error("Failed to read log file", e);
            return "Error reading log: " + e.getMessage();
        }
    }

    @GetMapping("/logs/info")
    public LogInfo info(@RequestParam(defaultValue = "backend") String source) {
        Path logFile = getLogFile(source);
        if (logFile == null) {
            return new LogInfo(source, "not found", 0);
        }
        try {
            long size = Files.size(logFile);
            return new LogInfo(source, logFile.toString(), size);
        } catch (Exception e) {
            return new LogInfo(source, logFile.toString(), -1);
        }
    }

    private Path getLogFile(String source) {
        // Spring Boot 从 backend/ 启动，user.dir = .../backend
        // 日志实际在 项目根目录/.run/hup/，需回退一级
        String projectRoot = Paths.get(System.getProperty("user.dir")).getParent().toString();
        switch (source) {
            case "backend":
                return firstExistingLog(projectRoot, "backend");
            case "frontend":
                return firstExistingLog(projectRoot, "frontend");
            default:
                return firstExistingLog(projectRoot, source);
        }
    }

    private Path firstExistingLog(String projectRoot, String source) {
        Path hupDir = Paths.get(projectRoot, ".run/hup");
        Path canonical = hupDir.resolve(source + ".log");
        if (Files.exists(canonical)) {
            return canonical;
        }
        Path stdout = hupDir.resolve(source + ".out.log");
        if (Files.exists(stdout)) {
            return stdout;
        }
        Path stderr = hupDir.resolve(source + ".err.log");
        if (Files.exists(stderr)) {
            return stderr;
        }
        return canonical;
    }

    private List<String> readLogLines(Path logFile) throws IOException {
        try {
            return Files.readAllLines(logFile);
        } catch (MalformedInputException e) {
            return Files.readAllLines(logFile, java.nio.charset.Charset.defaultCharset());
        }
    }

    private boolean isNoise(String line) {
        return line.contains("ClientAbortException")
                || line.contains("Broken pipe")
                || line.contains("OutputBuffer")
                || line.contains("SocketChannelImpl")
                || line.contains("ApplicationFilterChain")
                || line.contains("Coyote")
                || line.contains("TaskThread$WrappingRunnable");
    }

    public record LogInfo(String source, String path, long size) {}
}
