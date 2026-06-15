package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.tools.db.DbHealthService;
import com.winning.ihs.agentrt.tools.db.DbScopeResolver;
import com.winning.ihs.agentrt.tools.db.DbScopeResult;
import com.winning.ihs.agentrt.tools.db.DbToolSupport;
import com.winning.ihs.agentrt.tools.db.DatasourceService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** DB 状态 REST API — 供前台 UI 状态灯与下拉框 */
@RestController
@RequestMapping("/db")
public class DbController {

    @GetMapping("/status")
    public Result<Map<String, Object>> status(
            @RequestParam(required = false) String sessionId,
            @RequestParam(required = false, defaultValue = "false") boolean refresh) {
        if (sessionId != null && !sessionId.isBlank()) {
            RequestCtx.setCurrent(sessionId, RequestCtx.currentUserId(), RequestCtx.currentProviderId());
        }
        DbScopeResult scope = DbScopeResolver.resolveForRequest();
        if (!scope.hasAny()) {
            return Result.error(503, DbToolSupport.isZh() ? "无数据库配置" : "No database configured");
        }
        return Result.success(DbHealthService.buildStatusPayload(scope, null, refresh));
    }

    /**
     * GET /db/datasources?sessionId= — 数据源列表 + 工作区选中/连接状态（供连接器式 UI）
     */
    @GetMapping("/datasources")
    public Result<Map<String, Object>> listDatasources(
            @RequestParam(required = false) String sessionId) {
        if (sessionId != null && !sessionId.isBlank()) {
            RequestCtx.setCurrent(sessionId, RequestCtx.currentUserId(), RequestCtx.currentProviderId());
        }
        DbScopeResult scope = DbScopeResolver.resolve(null);
        if (!scope.hasAny()) {
            return Result.error(503, DbToolSupport.isZh() ? "无数据库配置" : "No database configured");
        }
        return Result.success(DatasourceService.listForWorkspace(sessionId));
    }
}
