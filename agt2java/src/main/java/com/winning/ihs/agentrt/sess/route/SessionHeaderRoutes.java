package com.winning.ihs.agentrt.sess.route;

/**
 * Session header routes — mirrors TS session/header/SessionHeaderRoutes.ts 1:1.
 *
 * TS SessionHeaderRoutes exposes HTTP endpoints for session title management:
 * - PATCH /session/:id/title — update session title
 *
 * Java adaptation: merged into existing SessionController.
 * This class serves as 1:1 structural alignment with TS.
 * The actual route handling is in SessionController.updateSession().
 */
// 会话头部路由集合，对应 TS 侧的 SessionHeaderRoutes.ts，用于会话标题管理，Java 侧合并到 SessionController 处理
public class SessionHeaderRoutes {

    /**
     * Get routes — mirrors TS SessionHeaderRoutes.getRoutes().
     *
     * In TS this returns a Hono sub-app. In Java, the routes are
     * already handled by SessionController.
     */
    // 获取路由信息，TS 侧返回 Hono 子应用，Java 侧路由已合并到 SessionController，仅做结构对齐
    public static String getRoutes() {
        // Routes merged into SessionController — structural 1:1 alignment only
        return "merged into SessionController";
    }
}