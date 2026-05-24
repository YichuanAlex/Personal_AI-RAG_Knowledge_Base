package com.winning.ihs.agentrt.sess.route;

/**
 * Session state routes — mirrors TS session/routes/SessionStateRoutes.ts 1:1.
 * State routes (status/pause/resume) are handled by SessionController.
 */
// 会话状态路由定义，对应 TS 侧的 SessionStateRoutes.ts，状态查询/暂停/恢复路由由 SessionController 处理
public class SessionStateRoutes {

    public static final String ROUTE_PREFIX = "/agentrt/session/state"; // 状态路由前缀
}