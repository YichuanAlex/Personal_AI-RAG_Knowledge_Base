package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import com.winning.ihs.agentrt.tools.db.DbDialect;
import com.winning.ihs.agentrt.tools.db.DbHealthService;
import com.winning.ihs.agentrt.tools.db.DbScopeResolver;
import com.winning.ihs.agentrt.tools.db.DbScopeResult;
import com.winning.ihs.agentrt.tools.db.DbSessionPreference;
import com.winning.ihs.agentrt.core.connector.ConnectorService;
import com.winning.ihs.agentrt.core.connector.SessionConnectorPreference;
import com.winning.ihs.agentrt.core.connector.WorkspaceRestService;
import com.winning.ihs.agentrt.tools.db.WorkspaceDbService;
import com.winning.ihs.agentrt.tools.db.DbToolSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.winning.ihs.agentrt.base.agtdto.SessionCreateRequest;
import com.winning.ihs.agentrt.base.agtdto.SessionUpdateRequest;
import com.winning.ihs.agentrt.mcp.conn.SessionMcpAuthService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthService;
import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.chat.compact.PipelineResult;
import com.winning.ihs.agentrt.chat.loop.CompactBridge;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.sess.flow.RevertInput;
import com.winning.ihs.agentrt.sess.flow.RevertMarker;
import com.winning.ihs.agentrt.sess.flow.SessionDiffEvent;
import com.winning.ihs.agentrt.sess.flow.SessionRevert;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import com.winning.ihs.agentrt.sess.state.SessionStatus;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * 会话 HTTP 路由 — 查询 / 修改 / Fork / 状态导出 全生命周期。
 * 分享相关路由统一由 ShareController (/share) 处理。
 */
@RestController
@RequestMapping("/session")
public class SessionController {
    private static final Logger log = LoggerFactory.getLogger(SessionController.class);

    // ── 查询 ──

    /**
     * GET / — 会话列表，支持 directory/userId/projectId/status 过滤
     * status 参数语义：0=IDLE, 1=ACTIVE, 5=ARCHIVED；默认列出非归档会话
     */
    @GetMapping
    public Result<List<Session>> listSessions(
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String directory,
            @RequestParam(required = false) String projectId,
            @RequestParam(required = false) Boolean roots,
            @RequestParam(required = false) Long start,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) Integer status) {
        List<Session> sessions;
        if (status != null) {
            // 按精确 status 筛选
            if (userId != null) {
                sessions = SessionService.INSTANCE.listByUser(userId, status);
            } else if (directory != null) {
                sessions = SessionService.INSTANCE.listByUser("usr_default", status);
            } else {
                sessions = SessionService.INSTANCE.listByUser("usr_default", status);
            }
        } else {
            // 默认列出非归档会话（排除 status=5 ARCHIVED）
            if (userId != null) {
                sessions = SessionService.INSTANCE.listActive(userId);
            } else if (directory != null) {
                sessions = SessionService.INSTANCE.listActiveByDirectory(directory);
            } else {
                sessions = SessionService.INSTANCE.listActive("usr_default");
            }
        }
        if (roots != null && roots) {
            sessions = sessions.stream()
                    .filter(s -> s.getParentId() == null || s.getParentId().isEmpty())
                    .toList();
        }
        if (start != null) {
            sessions = sessions.stream()
                    .filter(s -> s.getUpdatedAt() >= start)
                    .toList();
        }
        if (search != null) {
            String term = search.toLowerCase();
            sessions = sessions.stream()
                    .filter(s -> s.getTitle() != null && s.getTitle().toLowerCase().contains(term))
                    .toList();
        }
        if (limit != null && limit > 0 && sessions.size() > limit) {
            sessions = sessions.subList(0, limit);
        }
        return Result.success(sessions);
    }

    /**
     * GET /status — 所有会话的运行时状态（idle/busy）
     * 对齐 TS: SessionStatus.list() → Map<sessionID, SessionStatus.Info>
     */
    @GetMapping("/status")
    public Result<Map<String, Object>> getStatus() {
        Map<String, Boolean> busyMap = SessionStateTracker.INSTANCE.getAllStatus();
        Map<String, Object> result = new LinkedHashMap<>();
        busyMap.forEach((sessionId, isBusy) -> {
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("type", isBusy ? "busy" : "idle");
            if (isBusy) {
                SessionStateTracker.PromptState state = SessionStateTracker.INSTANCE.getSessionStates().get(sessionId);
                if (state != null) {
                    info.put("startedAt", state.getStartedAt());
                    if (state.getCurrentModel() != null) info.put("model", state.getCurrentModel());
                    if (state.getCurrentAgent() != null) info.put("agent", state.getCurrentAgent());
                }
            }
            result.put(sessionId, info);
        });
        return Result.success(result);
    }

    /**
     * GET /{sessionID} — 单会话详情
     * 对齐 TS: Session.get(sessionID)
     */
    @GetMapping("/{sessionID}")
    public Result<Session> getSession(@PathVariable String sessionID) {
        log.info("getSession: {}", sessionID);
        Session session = SessionService.INSTANCE.getById(sessionID);
        if (session == null) {
            return Result.error(404, "Session not found");
        }
        return Result.success(session);
    }

    @GetMapping("/{sessionID}/rest_auth")
    public Result<Map<String, String>> getRestAuth(@PathVariable String sessionID) {
        if (SessionRestAuthService.INSTANCE == null) {
            return Result.success(Map.of("status", "logged_out"));
        }
        return Result.success(SessionRestAuthService.INSTANCE.status(sessionID));
    }

    /**
     * POST /{sessionID}/rest_auth — demo 登录，写入运行时 REST 认证 cache
     */
    @PostMapping("/{sessionID}/rest_auth")
    public Result<Map<String, String>> postRestAuth(@PathVariable String sessionID,
                                                     @RequestBody Map<String, Object> body) {
        if (SessionRestAuthService.INSTANCE == null) {
            return Result.error(503, "SessionRestAuthService unavailable");
        }
        try {
            return Result.success(SessionRestAuthService.INSTANCE.login(sessionID, body));
        } catch (IllegalArgumentException e) {
            return Result.error(400, e.getMessage());
        } catch (Exception e) {
            log.warn("Session REST auth failed sessionId={}: {}", sessionID, e.getMessage());
            return Result.error(500, "登录失败: " + e.getMessage());
        }
    }

    /** POST /{sessionID}/mcp_auth — 保存内置 MCP 连接器凭据（tdx/img/tfs） */
    @PostMapping("/{sessionID}/mcp_auth")
    public Result<Map<String, String>> postMcpAuth(@PathVariable String sessionID,
                                                   @RequestBody Map<String, Object> body) {
        if (SessionMcpAuthService.INSTANCE == null) {
            return Result.error(503, "SessionMcpAuthService unavailable");
        }
        Object serverObj = body != null ? body.get("serverId") : null;
        String serverId = serverObj != null ? String.valueOf(serverObj).trim() : "";
        if (serverId.isBlank()) {
            return Result.error(400, "serverId is required");
        }
        @SuppressWarnings("unchecked")
        Map<String, String> env = body.get("env") instanceof Map<?, ?> raw
                ? raw.entrySet().stream().collect(java.util.stream.Collectors.toMap(
                e -> String.valueOf(e.getKey()), e -> String.valueOf(e.getValue())))
                : Map.of();
        SessionMcpAuthService.INSTANCE.save(sessionID, serverId, env);
        return Result.success(SessionMcpAuthService.INSTANCE.status(sessionID, serverId));
    }

    /**
     * GET /{sessionID}/children — 该会话 fork 出的子会话列表
     * 对齐 TS: Session.children(sessionID)
     */
    @GetMapping("/{sessionID}/children")
    public Result<List<Session>> getChildren(@PathVariable String sessionID) {
        return Result.success(SessionService.INSTANCE.getChildren(sessionID));
    }

    /**
     * GET /{sessionID}/todo — 该会话关联的待办列表
     * 对齐 TS: SessionTodo.get(sessionID)
     */
    @GetMapping("/{sessionID}/todo")
    public Result<List<SessionTodo.Info>> getTodo(@PathVariable String sessionID) {
        List<SessionTodo.Info> todos = SessionTodo.get(sessionID);
        return Result.success(todos);
    }

    /**
     * PUT /{sessionID}/todo — 更新待办状态（前端全部执行后持久化）
     */
    @PutMapping("/{sessionID}/todo")
    public Result<Boolean> updateTodo(@PathVariable String sessionID,
                                       @RequestBody List<SessionTodo.Info> todos) {
        if (todos == null) {
            return Result.error(400, "todos is required");
        }
        SessionTodo.update(sessionID, todos);
        return Result.success(true);
    }

    /**
     * PUT /{sessionID}/todo/{todoId} — 前端编排器按 id 单条更新待办状态
     */
    @PutMapping("/{sessionID}/todo/{todoId}")
    public Result<Boolean> updateTodoStatusById(@PathVariable String sessionID,
                                                 @PathVariable String todoId,
                                                 @RequestBody Map<String, String> body) {
        String status = body != null ? body.get("status") : null;
        if (status == null) {
            return Result.error(400, "status is required");
        }
        SessionTodo.UpdateResult result = SessionTodo.updateStatusById(sessionID, todoId, status);
        if (!result.isOk()) {
            return Result.error(409, result.getError());
        }
        return Result.success(true);
    }

    // ── 修改 ──

    /**
     * POST / — 创建会话
     * 对齐 TS: Session.create({ userId, projectId, directory, title })
     */
    @PostMapping
    public Result<Session> createSession(@RequestBody SessionCreateRequest request,
                                         @RequestParam(required = false) String directory) {
        // userId优先级：RequestCtx header > request body > 默认值
        String headerUserId = RequestCtx.currentUserId();
        String userId = headerUserId != null ? headerUserId
                : (request.getUserId() != null ? request.getUserId() : "usr_default");
        String projectId = request.getProjectId() != null ? request.getProjectId() : "default";
        String dir = directory != null ? directory
                : (request.getDirectory() != null ? request.getDirectory() : System.getProperty("user.dir"));
        String title = request.getTitle();
        Session session = SessionService.INSTANCE.create(userId, projectId, dir, title);
        if (WorkspaceRestService.INSTANCE != null) {
            WorkspaceRestService.INSTANCE.syncCurrentWorkspaceToSession(session.getId());
        }
        if (WorkspaceDbService.INSTANCE != null) {
            WorkspaceDbService.INSTANCE.syncCurrentWorkspaceToSession(session.getId());
        }
        log.info("Session created: {}", session.getId());
        return Result.success(session);
    }

    /**
     * DELETE /{sessionID} — 删除会话及关联数据
     * 对齐 TS: Session.remove(sessionID)
     */
    @DeleteMapping("/{sessionID}")
    public Result<Boolean> deleteSession(@PathVariable String sessionID) {
        SessionService.INSTANCE.delete(sessionID);
        log.info("Session deleted: {}", sessionID);
        return Result.success(true);
    }

    /**
     * PATCH /{sessionID} — 更新会话属性（title、time.archived）
     * 对齐 TS: Session.update(sessionID, draft => { title, time.archived }, { touch: false })
     */
    @PatchMapping("/{sessionID}")
    public Result<Session> updateSession(@PathVariable String sessionID,
                                          @RequestBody SessionUpdateRequest request) {
        Boolean archived = request.getArchived();
        Session session = SessionService.INSTANCE.update(sessionID, request.getTitle(), archived);
        return Result.success(session);
    }

    /**
     * PATCH /{sessionID}/datasource — 切换会话 db_query 数据源偏好
     */
    @PatchMapping("/{sessionID}/datasource")
    public Result<Map<String, Object>> updateDatasource(@PathVariable String sessionID,
                                                         @RequestBody Map<String, Object> body) {
        return Result.error(400, "数据源请使用 PATCH /workspace/datasource");
    }

    /**
     * PATCH /{sessionID}/connector — 切换会话内连接器启用状态（仅本会话，不改智能体配置）
     */
    @PatchMapping("/{sessionID}/connector")
    public Result<Map<String, Object>> updateConnector(@PathVariable String sessionID,
                                                        @RequestBody Map<String, Object> body) {
        Object kindObj = body != null ? body.get("kind") : null;
        Object idObj = body != null ? body.get("id") : null;
        Object enabledObj = body != null ? body.get("enabled") : null;
        String kind = kindObj != null ? String.valueOf(kindObj).trim() : "";
        String id = idObj != null ? String.valueOf(idObj).trim() : "";
        if (kind.isBlank() || id.isBlank() || enabledObj == null) {
            return Result.error(400, "kind, id and enabled are required");
        }
        if ("rest".equalsIgnoreCase(kind)) {
            return Result.error(400, "REST 连接器请使用 PATCH /workspace/connector");
        }
        boolean enabled = Boolean.TRUE.equals(enabledObj) || "true".equalsIgnoreCase(String.valueOf(enabledObj));
        RequestCtx.setCurrent(sessionID, RequestCtx.currentUserId(), RequestCtx.currentProviderId());
        SessionConnectorPreference.setEnabled(sessionID, kind, id, enabled);
        Object agentObj = body.get("agent");
        String agentName = agentObj != null ? String.valueOf(agentObj).trim() : "";
        if (agentName.isBlank()) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("kind", kind);
            payload.put("id", id);
            payload.put("sessionEnabled", enabled);
            return Result.success(payload);
        }
        var agentInfo = com.winning.ihs.agentrt.base.service.AgentService.INSTANCE.getAgent(agentName);
        if (agentInfo == null) {
            return Result.error(400, "Agent '" + agentName + "' not found");
        }
        return Result.success(ConnectorService.listForAgent(agentInfo, sessionID));
    }

    
    // ── Fork ──

    /**
     * POST /{sessionID}/fork — 从指定 message fork 出新会话
     * 对齐 TS: Session.fork({ sessionID, upToMessageId })
     */
    @PostMapping("/{sessionID}/fork")
    public Result<Session> forkSession(@PathVariable String sessionID,
                                        @RequestBody(required = false) Map<String, Object> body) {
        String upToMessageId = body != null ? (String) body.get("upToMessageId") : null;
        Session forked = SessionService.INSTANCE.fork(sessionID, "usr_default", upToMessageId);
        log.info("Session forked: {} → {}", sessionID, forked.getId());
        return Result.success(forked);
    }

    // ── 状态与导出 ──

    /**
     * POST /{sessionID}/revert — 回退到指定消息之前
     * 对齐 TS: SessionRevert.revert({ sessionID, messageID, partID })
     */
    @PostMapping("/{sessionID}/revert")
    public Result<Map<String, Object>> revertSession(@PathVariable String sessionID,
                                                       @RequestBody Map<String, String> body) {
        String messageID = body.get("messageID");
        String partID = body.get("partID");
        log.info("revert session: {} messageID={}", sessionID, messageID);
        RevertInput input = new RevertInput(sessionID, messageID, partID);
        RevertMarker marker = SessionRevert.revert(input);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("revert", Map.of(
                "messageID", marker.getMessageID() != null ? marker.getMessageID() : "",
                "partID", marker.getPartID() != null ? marker.getPartID() : "",
                "snapshot", marker.getSnapshot() != null ? marker.getSnapshot() : "",
                "diff", marker.getDiff() != null ? marker.getDiff() : ""
        ));
        return Result.success(result);
    }

    /**
     * POST /{sessionID}/unrevert — 恢复该会话中所有曾被 revert 的消息
     * 对齐 TS: SessionRevert.unrevert({ sessionID })
     */
    @PostMapping("/{sessionID}/unrevert")
    public Result<Boolean> unrevertSession(@PathVariable String sessionID) {
        log.info("unrevert session: {}", sessionID);
        boolean unreverted = SessionRevert.unrevert(sessionID);
        return Result.success(unreverted);
    }

    /**
     * POST /{sessionID}/summarize — AI 摘要压缩会话
     * 对齐 TS: SessionCompaction.create({ sessionID, agent, model, auto })
     */
    @PostMapping("/{sessionID}/summarize")
    public Result<Boolean> summarizeSession(@PathVariable String sessionID,
                                              @RequestBody(required = false) Map<String, Object> body) {
        String providerID = body != null ? (String) body.get("providerID") : null;
        String modelID = body != null ? (String) body.get("modelID") : null;
        boolean auto = body != null && Boolean.TRUE.equals(body.get("auto"));
        log.info("summarize session: {} providerID={} modelID={} auto={}", sessionID, providerID, modelID, auto);
        if (providerID == null) {
            providerID = AgentRTProp.INSTANCE.getEnabledProviders().stream().findFirst().orElse("wxp-dashscope");
        }
        if (modelID == null) {
            modelID = AgentRTProp.INSTANCE.getModel() != null
                    ? AgentRTProp.INSTANCE.getModel() : "glm-5.1";
        }
        PipelineResult pr = CompactBridge.INSTANCE.runPostCheckCompaction(sessionID, modelID);
        if (pr != null && pr.isFatal()) {
            return Result.error(500, "Compaction failed: context overflow cannot be recovered");
        }
        return Result.success(pr != null);
    }

    /**
     * GET /{sessionID}/export — 导出会话数据
     * 对齐 TS: SessionExportRoutes
     */
    @GetMapping("/{sessionID}/export")
    public Result<List<Map<String, Object>>> exportSession(@PathVariable String sessionID,
                                                             @RequestParam(required = false) String userMessageID) {
        log.info("export session: {} userMessageID={}", sessionID, userMessageID);
        Session session = SessionService.INSTANCE.getById(sessionID);
        if (session == null) {
            return Result.error(404, "Session not found");
        }
        List<Map<String, Object>> exportData = new ArrayList<>();
        Map<String, Object> sessionItem = new LinkedHashMap<>();
        sessionItem.put("type", "session");
        sessionItem.put("data", session);
        exportData.add(sessionItem);
        List<ChatMessage> messages = ChatService.INSTANCE.getMessages(sessionID);
        for (ChatMessage msg : messages) {
            Map<String, Object> messageItem = new LinkedHashMap<>();
            messageItem.put("type", "message");
            messageItem.put("data", msg.getInfo());
            exportData.add(messageItem);
            for (MessagePart part : msg.getParts()) {
                Map<String, Object> partItem = new LinkedHashMap<>();
                partItem.put("type", "part");
                partItem.put("data", part);
                exportData.add(partItem);
            }
        }
        return Result.success(exportData);
    }

    /**
     * GET /{sessionID}/diff — 获取某条用户消息导致的文件变更 diff
     * 对齐 TS: SessionSummary.diff({ sessionID, messageID })
     */
    @GetMapping("/{sessionID}/diff")
    public Result<List<SessionDiffEvent.FileDiff>> getDiff(@PathVariable String sessionID,
                                                            @RequestParam(required = false) String messageID) {
        log.info("getDiff: {} messageID={}", sessionID, messageID);
        return Result.success(List.of());
    }
}