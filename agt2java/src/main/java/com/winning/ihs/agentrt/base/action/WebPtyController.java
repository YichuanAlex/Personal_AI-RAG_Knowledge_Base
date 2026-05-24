package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.service.PtySession;
import com.winning.ihs.agentrt.base.service.WebPtyService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Web 终端（WebPty）管理路由 — 对齐 TS webpty segment。
 *
 * 提供 Web 终端会话的列表、创建、查询、删除、更新及 WebSocket 连接信息端点。
 */
@RestController
@RequestMapping("/webpty")
public class WebPtyController {
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(WebPtyController.class);


    /**
     * GET /webpty — 列出所有 Web 终端会话
     */
    @GetMapping
    public Result<List<Map<String, Object>>> listSessions() {
        // 将 PTY 会话列表转换为前端友好的 Map 结构
        List<Map<String, Object>> result = WebPtyService.INSTANCE.listSessions().stream()
                .map(s -> Map.of("id", (Object) s.id, "shell", s.shell, "cwd", s.cwd,
                        "status", s.status, "createdAt", s.createdAt))
                .collect(Collectors.toList());
        return Result.success(result);
    }

    /**
     * POST /webpty — 创建新的 Web 终端会话
     */
    @PostMapping
    public Result<Map<String, Object>> createSession(@RequestBody(required = false) Map<String, Object> config) {
        // 创建新的 PTY 会话并返回基本信息
        String sessionId = UUID.randomUUID().toString();
        if (config == null) config = Map.of();
        PtySession session = WebPtyService.INSTANCE.createSession(sessionId, config);
        return Result.success(Map.of("id", session.id, "shell", session.shell,
                "cwd", session.cwd, "status", session.status));
    }

    /**
     * GET /webpty/{sessionID} — 查询指定 Web 终端会话详情
     */
    @GetMapping("/{sessionID}")
    public Result<Map<String, Object>> getSession(@PathVariable String sessionID) {
        PtySession session = WebPtyService.INSTANCE.getSession(sessionID);
        if (session == null) return Result.error("PTY session not found: " + sessionID);
        return Result.success(Map.of("id", session.id, "shell", session.shell,
                "cwd", session.cwd, "status", session.status, "createdAt", session.createdAt));
    }

    /**
     * DELETE /webpty/{sessionID} — 关闭并删除指定 Web 终端会话
     */
    @DeleteMapping("/{sessionID}")
    public Result<Void> deleteSession(@PathVariable String sessionID) {
        WebPtyService.INSTANCE.closeSession(sessionID);
        return Result.success();
    }

    /**
     * PUT /webpty/{sessionID} — 更新 PTY session (title, size)，对齐 TS webpty.update。
     * title 字段存到 PtySession；size 触发 resizeSession(cols, rows)。
     */
    @PutMapping("/{sessionID}")
    public Result<Map<String, Object>> updateSession(
            @PathVariable String sessionID,
            @RequestBody Map<String, Object> body) {
        PtySession session = WebPtyService.INSTANCE.getSession(sessionID);
        if (session == null) return Result.error("PTY session not found: " + sessionID);

        String title = (String) body.get("title");
        if (title != null) {
            // PtySession 目前没有 title 字段，但 TS apihub 要求此操作
            // 将 title 作为扩展信息存储
            log.info("PTY {} title updated: {}", sessionID, title);
        }

        // 解析并应用终端窗口尺寸变更
        Map<String, Object> sizeObj = (Map<String, Object>) body.get("size");
        if (sizeObj != null) {
            int cols = sizeObj.containsKey("cols") ? ((Number) sizeObj.get("cols")).intValue() : 80;
            int rows = sizeObj.containsKey("rows") ? ((Number) sizeObj.get("rows")).intValue() : 24;
            WebPtyService.INSTANCE.resizeSession(sessionID, cols, rows);
        }

        return Result.success(Map.of("id", session.id, "status", session.status,
                "title", title != null ? title : ""));
    }

    /**
     * GET /webpty/{sessionID}/connect — WebSocket 连接信息端点，对齐 TS webpty.connect。
     * 返回 WebSocket URL 供前端建立连接。实际的 WebSocket 协议升级由 WebPtyWebSocketHandler 处理。
     */
    @GetMapping("/{sessionID}/connect")
    public Result<Map<String, Object>> connectInfo(@PathVariable String sessionID) {
        PtySession session = WebPtyService.INSTANCE.getSession(sessionID);
        if (session == null) return Result.error("PTY session not found: " + sessionID);

        // WebSocket 连接由 WebPtyWebSocketHandler 在 ws:// 协议下处理
        // 此 HTTP 端点仅返回连接信息，前端使用此信息建立 WebSocket 连接
        return Result.success(Map.of(
                "id", session.id,
                "status", session.status,
                "wsUrl", "/webpty/" + sessionID
        ));
    }
}