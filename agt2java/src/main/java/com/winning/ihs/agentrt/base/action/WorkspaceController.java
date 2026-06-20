package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.connector.ConnectorService;
import com.winning.ihs.agentrt.core.connector.WorkspaceRestService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthService;
import com.winning.ihs.agentrt.tools.db.DatasourceService;
import com.winning.ihs.agentrt.tools.db.WorkspaceDbService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 工作区级 REST 连接器与认证 — 欢迎页无 sessionId 也可登录与选择 REST 环境。
 */
@RestController
@RequestMapping("/workspace")
public class WorkspaceController {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceController.class);

    @GetMapping("/rest_auth")
    public Result<Map<String, String>> getRestAuth() {
        WorkspaceRestService ws = WorkspaceRestService.INSTANCE;
        if (ws == null) {
            return Result.success(Map.of("status", "logged_out"));
        }
        return Result.success(ws.status(WorkspaceRestService.currentWorkspaceKey()));
    }

    @PostMapping("/rest_auth")
    public Result<Map<String, String>> postRestAuth(@RequestBody Map<String, Object> body) {
        WorkspaceRestService ws = WorkspaceRestService.INSTANCE;
        if (ws == null) {
            return Result.error(503, "WorkspaceRestService unavailable");
        }
        try {
            return Result.success(ws.login(WorkspaceRestService.currentWorkspaceKey(), body));
        } catch (IllegalArgumentException e) {
            return Result.error(400, e.getMessage());
        } catch (Exception e) {
            log.warn("Workspace REST auth failed: {}", e.getMessage());
            return Result.error(500, "登录失败: " + e.getMessage());
        }
    }

    /**
     * POST /workspace/rest_auth/sync — 将工作区 REST 态同步到指定会话（新会话继承）
     */
    @PostMapping("/rest_auth/sync")
    public Result<Map<String, String>> syncRestAuthToSession(@RequestBody Map<String, Object> body) {
        Object sessionObj = body != null ? body.get("sessionId") : null;
        String sessionId = sessionObj != null ? String.valueOf(sessionObj).trim() : "";
        if (sessionId.isBlank()) {
            return Result.error(400, "sessionId is required");
        }
        WorkspaceRestService ws = WorkspaceRestService.INSTANCE;
        if (ws == null) {
            return Result.error(503, "WorkspaceRestService unavailable");
        }
        ws.syncCurrentWorkspaceToSession(sessionId);
        if (SessionRestAuthService.INSTANCE == null) {
            return Result.success(Map.of("status", "logged_out"));
        }
        return Result.success(SessionRestAuthService.INSTANCE.status(sessionId));
    }

    /**
     * PATCH /workspace/connector — 工作区级 REST 连接器互斥开关
     */
    @PatchMapping("/connector")
    public Result<Map<String, Object>> updateConnector(@RequestBody Map<String, Object> body) {
        Object kindObj = body != null ? body.get("kind") : null;
        Object idObj = body != null ? body.get("id") : null;
        Object enabledObj = body != null ? body.get("enabled") : null;
        String kind = kindObj != null ? String.valueOf(kindObj).trim() : "";
        String id = idObj != null ? String.valueOf(idObj).trim() : "";
        if (!"rest".equalsIgnoreCase(kind)) {
            return Result.error(400, "工作区连接器仅支持 REST，MCP 请使用 PATCH /session/{id}/connector");
        }
        if (id.isBlank() || enabledObj == null) {
            return Result.error(400, "id and enabled are required");
        }
        boolean enabled = Boolean.TRUE.equals(enabledObj) || "true".equalsIgnoreCase(String.valueOf(enabledObj));
        WorkspaceRestService ws = WorkspaceRestService.INSTANCE;
        if (ws == null) {
            return Result.error(503, "WorkspaceRestService unavailable");
        }
        try {
            Map<String, Object> patchResult = ws.setRestConnectorEnabled(
                    WorkspaceRestService.currentWorkspaceKey(), id, enabled);
            Object agentObj = body.get("agent");
            String agentName = agentObj != null ? String.valueOf(agentObj).trim() : "";
            if (agentName.isBlank()) {
                return Result.success(patchResult);
            }
            Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
            if (runtime == null) {
                return Result.error(400, "Agent '" + agentName + "' not found");
            }
            AgentInfo agentInfo = runtime.info();
            String sessionId = RequestCtx.currentSessionId();
            if (sessionId != null && !sessionId.isBlank()) {
                ws.syncCurrentWorkspaceToSession(sessionId);
            }
            Map<String, Object> payload = new LinkedHashMap<>(ConnectorService.listForAgent(agentInfo, sessionId));
            payload.putAll(patchResult);
            return Result.success(payload);
        } catch (IllegalArgumentException e) {
            return Result.error(400, e.getMessage());
        }
    }

    @GetMapping("/db_connect")
    public Result<Map<String, String>> getDbConnect() {
        WorkspaceDbService ws = WorkspaceDbService.INSTANCE;
        if (ws == null) {
            return Result.success(Map.of("status", "disconnected"));
        }
        return Result.success(ws.status(WorkspaceDbService.currentWorkspaceKey()));
    }

    @PostMapping("/db_connect")
    public Result<Map<String, String>> postDbConnect(@RequestBody Map<String, Object> body) {
        WorkspaceDbService ws = WorkspaceDbService.INSTANCE;
        if (ws == null) {
            return Result.error(503, "WorkspaceDbService unavailable");
        }
        try {
            return Result.success(ws.connect(WorkspaceDbService.currentWorkspaceKey(), body));
        } catch (IllegalArgumentException e) {
            return Result.error(400, e.getMessage());
        } catch (Exception e) {
            log.warn("Workspace DB connect failed: {}", e.getMessage());
            return Result.error(500, "连接失败: " + e.getMessage());
        }
    }

    @PostMapping("/db_connect/sync")
    public Result<Map<String, String>> syncDbConnectToSession(@RequestBody Map<String, Object> body) {
        Object sessionObj = body != null ? body.get("sessionId") : null;
        String sessionId = sessionObj != null ? String.valueOf(sessionObj).trim() : "";
        if (sessionId.isBlank()) {
            return Result.error(400, "sessionId is required");
        }
        WorkspaceDbService ws = WorkspaceDbService.INSTANCE;
        if (ws == null) {
            return Result.error(503, "WorkspaceDbService unavailable");
        }
        ws.syncCurrentWorkspaceToSession(sessionId);
        return Result.success(ws.status(WorkspaceDbService.currentWorkspaceKey()));
    }

    @PatchMapping("/datasource")
    public Result<Map<String, Object>> updateDatasource(@RequestBody Map<String, Object> body) {
        Object idObj = body != null ? body.get("id") : null;
        Object enabledObj = body != null ? body.get("enabled") : null;
        String id = idObj != null ? String.valueOf(idObj).trim() : "";
        if (id.isBlank() || enabledObj == null) {
            return Result.error(400, "id and enabled are required");
        }
        boolean enabled = Boolean.TRUE.equals(enabledObj) || "true".equalsIgnoreCase(String.valueOf(enabledObj));
        WorkspaceDbService ws = WorkspaceDbService.INSTANCE;
        if (ws == null) {
            return Result.error(503, "WorkspaceDbService unavailable");
        }
        try {
            Map<String, Object> patchResult = ws.setDatasourceEnabled(
                    WorkspaceDbService.currentWorkspaceKey(), id, enabled);
            String sessionId = RequestCtx.currentSessionId();
            if (sessionId != null && !sessionId.isBlank()) {
                ws.syncCurrentWorkspaceToSession(sessionId);
            }
            Map<String, Object> payload = new LinkedHashMap<>(DatasourceService.listForWorkspace(sessionId));
            payload.putAll(patchResult);
            return Result.success(payload);
        } catch (IllegalArgumentException e) {
            return Result.error(400, e.getMessage());
        }
    }
}
