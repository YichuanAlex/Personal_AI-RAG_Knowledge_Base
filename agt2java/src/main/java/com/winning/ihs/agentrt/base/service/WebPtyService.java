package com.winning.ihs.agentrt.base.service;


import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * WebPTY Service — manages pseudo-terminal sessions for browser-based terminal access.
 *
 * Each session spawns a PTY subprocess (bash/sh) and bridges stdin/stdout over WebSocket.
 * Mirrors the TS WebPTY pattern: create session → spawn process → WebSocket → bidirectional I/O.
 */
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class WebPtyService {

    /** Spring 构造后设置静态实例 */
    public WebPtyService() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile WebPtyService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(WebPtyService.class);

    /** PTY session 映射表：sessionId → PtySession */
    private final Map<String, PtySession> sessions = new ConcurrentHashMap<>();

    /**
     * 创建 PTY session — 启动 shell 子进程。
     */
    public PtySession createSession(String sessionId, Map<String, Object> config) {
        final String effectiveSessionId = sessionId != null ? sessionId : UUID.randomUUID().toString();

        // 关闭已有的同 ID session
        closeSession(effectiveSessionId);

        String shell = (String) config.getOrDefault("shell", "/bin/bash");
        String cwd = (String) config.getOrDefault("cwd", System.getProperty("user.home"));
        Map<String, String> env = (Map<String, String>) config.getOrDefault("env", Map.of());

        try {
            ProcessBuilder pb = new ProcessBuilder(shell, "-i"); // interactive shell
            pb.directory(new File(cwd));

            // 合并环境变量
            Map<String, String> processEnv = pb.environment();
            processEnv.putAll(env);
            processEnv.put("TERM", "xterm-256color");

            Process process = pb.start();

            PtySession session = new PtySession();
            session.id = effectiveSessionId;
            session.process = process;
            session.shell = shell;
            session.cwd = cwd;
            session.status = "running";
            session.createdAt = System.currentTimeMillis();

            sessions.put(effectiveSessionId, session);

            // 启动 stderr 读取线程，记录进程错误
            Thread stderrThread = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        log.debug("[PTY:{} stderr] {}", effectiveSessionId, line);
                    }
                } catch (IOException e) {
                    // 流关闭 — 进程终止
                }
            }, "pty-stderr-" + sessionId);
            stderrThread.setDaemon(true);
            stderrThread.start();

            // 启动进程监控线程
            Thread watcherThread = new Thread(() -> {
                try {
                    int exitCode = process.waitFor();
                    session.status = "exited";
                    session.exitCode = exitCode;
                    log.info("PTY session {} exited with code {}", effectiveSessionId, exitCode);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "pty-watcher-" + sessionId);
            watcherThread.setDaemon(true);
            watcherThread.start();

            log.info("PTY session {} created (shell: {}, cwd: {})", effectiveSessionId, shell, cwd);
            return session;

        } catch (IOException e) {
            log.error("Failed to create PTY session {}: {}", effectiveSessionId, e.getMessage());
            throw new RuntimeException("PTY creation failed", e);
        }
    }

    /**
     * 向 PTY 进程 stdin 写入数据。
     */
    public void writeToSession(String sessionId, String data) {
        PtySession session = sessions.get(sessionId);
        if (session == null || session.process == null) {
            throw new IllegalArgumentException("PTY session not found: " + sessionId);
        }

        try {
            OutputStream os = session.process.getOutputStream();
            os.write(data.getBytes());
            os.flush();
        } catch (IOException e) {
            log.error("Failed to write to PTY session {}: {}", sessionId, e.getMessage());
            throw new RuntimeException("PTY write failed", e);
        }
    }

    /**
     * 从 PTY 进程 stdout 读取可用数据。
     */
    public String readFromSession(String sessionId) {
        PtySession session = sessions.get(sessionId);
        if (session == null || session.process == null) {
            throw new IllegalArgumentException("PTY session not found: " + sessionId);
        }

        try {
            InputStream is = session.process.getInputStream();
            byte[] buffer = new byte[4096];
            int available = is.available();
            if (available > 0) {
                int read = is.read(buffer, 0, Math.min(available, buffer.length));
                return new String(buffer, 0, read);
            }
            return "";
        } catch (IOException e) {
            log.error("Failed to read from PTY session {}: {}", sessionId, e.getMessage());
            return "";
        }
    }

    /**
     * 调整 PTY 终端大小（行数/列数）。
     */
    public void resizeSession(String sessionId, int cols, int rows) {
        PtySession session = sessions.get(sessionId);
        if (session == null) return;

        writeToSession(sessionId, "stty cols " + cols + " rows " + rows + "\n");
        log.debug("PTY session {} resized to cols={}, rows={}", sessionId, cols, rows);
    }

    /**
     * 关闭 PTY session 并终止进程。
     */
    public void closeSession(String sessionId) {
        PtySession session = sessions.remove(sessionId);
        if (session != null && session.process != null) {
            session.process.destroyForcibly();
            session.status = "closed";
            log.info("PTY session {} closed", sessionId);
        }
    }

    /**
     * 列出所有活跃的 PTY session。
     */
    public List<PtySession> listSessions() {
        return new ArrayList<>(sessions.values());
    }

    /**
     * 获取指定的 PTY session。
     */
    public PtySession getSession(String sessionId) {
        return sessions.get(sessionId);
    }

    /** 获取所有 session 映射表 */
    public Map<String, PtySession> getSessions() { return sessions; }

    /** 应用关闭时兜底终止所有残留 PTY 子进程，防止 OS 进程 + 文件描述符泄露。 */
    @PreDestroy
    public void shutdown() {
        new ArrayList<>(sessions.keySet()).forEach(this::closeSession);
    }
}