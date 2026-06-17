package com.winning.ihs.agentrt.base.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.net.URI;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import jakarta.annotation.PreDestroy;

/**
 * WebPTY WebSocket 处理器 — 桥接浏览器与 PTY 子进程。
 *
 * WebSocket 消息协议：
 * - 客户端 → 服务端: { type: "input", data: "shell 命令文本" }
 * - 客户端 → 服务端: { type: "resize", cols: 80, rows: 24 }
 * - 服务端 → 客户端: { type: "output", data: "shell 输出文本" }
 * - 服务端 → 客户端: { type: "exit", code: 0 }
 */
import org.springframework.stereotype.Service;

@Service
public class WebPtyWebSocketHandler extends TextWebSocketHandler {

    /** Spring 构造后设置静态实例 */
    public WebPtyWebSocketHandler() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile WebPtyWebSocketHandler INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(WebPtyWebSocketHandler.class);


    // WebSocket session ID → PTY session ID 映射
    private final Map<String, String> wsToPty = new ConcurrentHashMap<>();

    // 输出读取的定时任务映射
    private final Map<String, ScheduledFuture<?>> outputReaders = new ConcurrentHashMap<>();

    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(4); // 定时线程池

    /** WebSocket 连接建立 — 从 URI 提取 PTY session ID 或自动创建 */
    public void afterConnectionEstablished(WebSocketSession session) {
        // 从 URI query 中提取 PTY session ID：/agentrt/webpty/ws?sessionID=xxx
        URI uri = session.getUri();
        String extractedSessionId = null;
        if (uri != null && uri.getQuery() != null) {
            String query = uri.getQuery();
            for (String param : query.split("&")) {
                String[] kv = param.split("=", 2);
                if (kv.length == 2 && "sessionID".equals(kv[0])) {
                    extractedSessionId = kv[1];
                }
            }
        }

        final String ptySessionId;
        if (extractedSessionId != null) {
            ptySessionId = extractedSessionId;
        } else {
            // 自动创建新的 PTY session
            ptySessionId = UUID.randomUUID().toString();
            WebPtyService.INSTANCE.createSession(ptySessionId, Map.of());
        }

        wsToPty.put(session.getId(), ptySessionId);
        log.info("WebSocket connected for PTY session {}", ptySessionId);

        // 启动定期输出读取 — 将 PTY stdout 推送到 WebSocket
        ScheduledFuture<?> future = scheduler.scheduleAtFixedRate(() -> {
            try {
                if (session.isOpen()) {
                    String output = WebPtyService.INSTANCE.readFromSession(ptySessionId);
                    if (output != null && !output.isEmpty()) {
                        session.sendMessage(new TextMessage("{\"type\":\"output\",\"data\":\"" +
                                escapeJson(output) + "\"}"));
                    }

                    // 检查进程是否已退出
                    PtySession ptySession = WebPtyService.INSTANCE.getSession(ptySessionId);
                    if (ptySession != null && "exited".equals(ptySession.status)) {
                        session.sendMessage(new TextMessage("{\"type\":\"exit\",\"code\":" +
                                ptySession.exitCode + "}"));
                        outputReaders.remove(session.getId());
                    }
                }
            } catch (Exception e) {
                log.warn("Output reader error for PTY {}: {}", ptySessionId, e.getMessage());
            }
        }, 0, 50, TimeUnit.MILLISECONDS); // 50ms polling interval

        outputReaders.put(session.getId(), future);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        String payload = message.getPayload();
        String ptySessionId = wsToPty.get(session.getId());
        if (ptySessionId == null) return;

        try {
            // 解析简单 JSON 格式消息
            if (payload.contains("\"type\":\"input\"") || payload.contains("\"type\": \"input\"")) {
                String data = extractJsonValue(payload, "data");
                if (data != null) {
                    WebPtyService.INSTANCE.writeToSession(ptySessionId, data);
                }
            } else if (payload.contains("\"type\":\"resize\"") || payload.contains("\"type\": \"resize\"")) {
                int cols = extractJsonInt(payload, "cols");
                int rows = extractJsonInt(payload, "rows");
                if (cols > 0 && rows > 0) {
                    WebPtyService.INSTANCE.resizeSession(ptySessionId, cols, rows);
                }
            }
        } catch (Exception e) {
            log.warn("WebSocket message handling error: {}", e.getMessage());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        cleanupWsSession(session.getId(), "closed status=" + status);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.error("WebSocket transport error for session {}: {}", session.getId(), exception.getMessage());
        // 传输错误后 Spring 不保证一定回调 afterConnectionClosed，必须主动清理，
        // 否则 PTY 子进程 + 两个管道流 + 输出读取定时任务会永久残留。
        cleanupWsSession(session.getId(), "transportError");
    }

    /**
     * 释放一个 WebSocket 对应的所有资源 — 幂等，可被 onClose / onError 重复调用。
     * 取消输出读取定时任务、关闭 PTY 子进程并移除映射。
     */
    private void cleanupWsSession(String wsSessionId, String reason) {
        String ptySessionId = wsToPty.remove(wsSessionId);
        ScheduledFuture<?> future = outputReaders.remove(wsSessionId);
        if (future != null) future.cancel(false);
        if (ptySessionId != null) {
            WebPtyService.INSTANCE.closeSession(ptySessionId);
            log.info("WebSocket cleaned up for PTY session {} ({})", ptySessionId, reason);
        }
    }

    /** 应用关闭时回收定时线程池（非 daemon）并清理残留 PTY 会话，避免阻塞 JVM 退出 + 进程泄露。 */
    @PreDestroy
    public void shutdown() {
        scheduler.shutdownNow();
        outputReaders.values().forEach(f -> f.cancel(false));
        outputReaders.clear();
        new ArrayList<>(wsToPty.values()).forEach(ptyId -> {
            try {
                WebPtyService.INSTANCE.closeSession(ptyId);
            } catch (Exception ignored) {
                /* ignore */
            }
        });
        wsToPty.clear();
    }

    // ===== 工具方法 =====

    /** 简单 JSON 值提取 — 查找 "key":"value" 模式 */
    private String extractJsonValue(String json, String key) {
        // 简化提取 — 找到 "key":"value" 模式
        String pattern = "\"" + key + "\"";
        int idx = json.indexOf(pattern);
        if (idx < 0) return null;

        // 找到冒号后的值
        int colonIdx = json.indexOf(':', idx + pattern.length());
        if (colonIdx < 0) return null;

        // 找到值的起始引号
        int startQuote = json.indexOf('"', colonIdx + 1);
        if (startQuote < 0) return null;

        // 找到值的结束引号
        int endQuote = json.indexOf('"', startQuote + 1);
        if (endQuote < 0) return null;

        return json.substring(startQuote + 1, endQuote);
    }

    /** 简单 JSON 整数值提取 — 查找 "key":value 模式 */
    private int extractJsonInt(String json, String key) {
        String pattern = "\"" + key + "\"";
        int idx = json.indexOf(pattern);
        if (idx < 0) return 0;

        int colonIdx = json.indexOf(':', idx + pattern.length());
        if (colonIdx < 0) return 0;

        // 找到数值
        int start = colonIdx + 1;
        while (start < json.length() && (json.charAt(start) == ' ' || json.charAt(start) == '\t')) start++;

        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) end++;

        if (start == end) return 0;
        return Integer.parseInt(json.substring(start, end));
    }

    /** JSON 字符串转义 — 处理特殊字符 */
    private String escapeJson(String text) {
        return text.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    /** 获取 WebSocket 到 PTY 的映射表 */
    public Map<String, String> getWsToPty() { return wsToPty; }
}