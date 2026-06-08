package com.winning.ihs.agentrt.core.avatar;

import com.winning.ihs.agentrt.core.config.AvatarAuthConfig;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
    * Git 命令执行工具 — AvatarBundleManager 与 GitBundleSyncer 共享
 */
public final class GitCommandRunner {

    private GitCommandRunner() {}

    private static final Map<String, Object> pendingOps = new ConcurrentHashMap<>();

    public static String runGit(List<String> args, Path cwd) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(args);
        ProcessBuilder pb = new ProcessBuilder(command);
        if (cwd != null) {
            pb.directory(cwd.toFile());
        }
        pb.environment().put("GIT_TERMINAL_PROMPT", "0");
        pb.redirectErrorStream(true);
        Process process = pb.start();
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!output.isEmpty()) output.append('\n');
                output.append(line);
            }
        }
        int code = process.waitFor();
        if (code != 0) {
            throw new RuntimeException("git " + String.join(" ", args) + " failed: " + output);
        }
        return output.toString().trim();
    }

    public static String gitHead(Path localPath) {
        try {
            return runGit(List.of("-C", localPath.toString(), "rev-parse", "HEAD"), null);
        } catch (Exception e) {
            return null;
        }
    }

    public static String buildAuthenticatedUrl(String url, AvatarAuthConfig auth) {
        if (auth == null || auth.getUsername() == null) return url;
        try {
            URI uri = URI.create(url);
            String userInfo = auth.getUsername()
                    + (auth.getPassword() != null ? ":" + auth.getPassword() : "");
            return new URI(uri.getScheme(), userInfo, uri.getHost(), uri.getPort(),
                    uri.getPath(), uri.getQuery(), uri.getFragment()).toString();
        } catch (Exception e) {
            return url;
        }
    }

    public static Path resolvePath(String bundlePath, Path baseDir) {
        if (bundlePath.startsWith("~/")) {
            String home = System.getenv("HOME");
            if (home == null || home.isBlank()) {
                home = System.getProperty("user.home", "/root");
            }
            return Path.of(home, bundlePath.substring(2));
        }
        Path path = Path.of(bundlePath);
        if (path.isAbsolute()) return path;
        return baseDir.resolve(path);
    }

    public static void runSingleFlight(String key, Runnable action) throws Exception {
        Object lock = pendingOps.computeIfAbsent(key, k -> new Object());
        synchronized (lock) {
            try {
                action.run();
            } finally {
                pendingOps.remove(key);
            }
        }
    }

    public static boolean pathExists(Path path) {
        return Files.exists(path);
    }
}