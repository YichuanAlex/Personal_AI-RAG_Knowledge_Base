package com.winning.ihs.agentrt.core.mcpsdk;

import org.springframework.web.util.HtmlUtils;

/**
    * OAuth 回调 HTML 页面生成器 — 防 XSS 转义后拼接
    * 生成 OAuth 认证成功/失败后的 HTML 响应页面，所有动态内容经过 HTML 转义防止 XSS 攻击
 */
public final class McpOAuthCallbackHtml {

    private McpOAuthCallbackHtml() {} // 禁止实例化 — 纯静态工具类

    /** 生成认证成功页面 HTML — 展示服务端名称和操作提示 */
    public static String successHtml(String serverName) {
        return "<html><body><h2>Authentication Successful</h2>" +
                "<p>You have successfully authenticated with " + HtmlUtils.htmlEscape(serverName) + ".</p>" +
                "<p>You can now close this page and return to the application.</p>" +
                "</body></html>";
    }

    /** 生成认证失败页面 HTML — 展示错误信息和重试建议 */
    public static String errorHtml(String error) {
        return "<html><body><h2>Authentication Failed</h2>" +
                "<p>Error: " + HtmlUtils.htmlEscape(error) + "</p>" +
                "<p>Please try again or contact support.</p>" +
                "</body></html>";
    }
}