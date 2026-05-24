package com.winning.ihs.agentrt.sess.route;

/**
 * Session message routes — mirrors TS session/routes/SessionMessageRoutes.ts 1:1.
 * Session message routes (send/receive) are handled by SessionController.
 */
// 会话消息路由定义，对应 TS 侧的 SessionMessageRoutes.ts，消息发送/接收路由由 SessionController 处理
public class SessionMessageRoutes {

    public static final String ROUTE_PREFIX = "/agentrt/session/message"; // 消息路由前缀
}