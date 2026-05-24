package com.winning.ihs.agentrt.sess.route;

/**
 * Session export routes — mirrors TS session/routes/SessionExportRoutes.ts 1:1.
 * Session export routes (export/download) are handled by SessionController.
 */
// 会话导出路由定义，对应 TS 侧的 SessionExportRoutes.ts，导出/下载路由由 SessionController 处理
public class SessionExportRoutes {

    public static final String ROUTE_PREFIX = "/agentrt/session/export"; // 导出路由前缀
}