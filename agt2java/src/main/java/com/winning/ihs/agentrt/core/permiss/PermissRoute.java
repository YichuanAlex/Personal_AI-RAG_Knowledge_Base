package com.winning.ihs.agentrt.core.permiss;

/**
 * 权限 HTTP 路由定义 — 对应 TS 端 permiss/PermissRoute.ts。
 *
 * TS PermissionRoute 定义权限相关的 HTTP 路由：
 * - GET / （列出待审批权限）
 * - POST /:requestID/reply （回复权限请求）
 *
 * Java 适配：路由前缀和路径常量供 PermissionController 使用。
 * 纯静态常量，不使用 Spring 注解。
 */
public class PermissRoute {

    /** 权限端点路由前缀 — 对应 TS 端 PermissionRoute */
    public static final String ROUTE_PREFIX = "/agentrt/permission";

    /** 列出待审批权限的路由路径 — 对应 TS 端 PermissionRoute.registerListRoute */
    public static final String LIST_PATH = "/";

    /** 回复权限请求的路由路径 — 对应 TS 端 PermissionRoute.registerReplyRoute */
    public static final String REPLY_PATH = "/{requestID}/reply";

    /** 回复端点的路径模板 */
    public static final String REPLY_PATH_TEMPLATE = "/%s/reply";

    /** 构建完整的回复 URL — 辅助方法 */
    public static String replyUrl(String requestID) {
        return ROUTE_PREFIX + String.format(REPLY_PATH_TEMPLATE, requestID);
    }

    /** 构建完整的列表 URL — 辅助方法 */
    public static String listUrl() {
        return ROUTE_PREFIX + LIST_PATH;
    }
}