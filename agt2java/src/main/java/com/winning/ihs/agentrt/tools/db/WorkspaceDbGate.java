package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.base.server.RequestCtx;

/**
 * 判断当前会话是否可向 LLM 暴露 DB 工具（db_query 等）。
 * 必须：catalog 存在 + 工作区已选中数据源 + 该数据源已连接。
 */
public final class WorkspaceDbGate {

    private WorkspaceDbGate() {}

    public static boolean isDbAvailableForSession(String sessionId) {
        if (!DbConfigLoader.hasConfig()) {
            return false;
        }
        WorkspaceDbService ws = WorkspaceDbService.INSTANCE;
        if (ws == null) {
            return false;
        }
        if (sessionId != null && !sessionId.isBlank()) {
            ws.syncCurrentWorkspaceToSession(sessionId);
        }
        String workspaceKey = WorkspaceDbService.currentWorkspaceKey();
        if (!ws.hasActiveDatasource(workspaceKey)) {
            return false;
        }
        return ws.hasConnectedDatasource(workspaceKey);
    }

    public static boolean isDbAvailableForCurrentSession() {
        return isDbAvailableForSession(RequestCtx.currentSessionId());
    }
}
