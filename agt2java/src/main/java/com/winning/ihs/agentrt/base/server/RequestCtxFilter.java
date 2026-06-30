package com.winning.ihs.agentrt.base.server;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 每个 HTTP 请求绑定 userId/sessionId — 对齐 TS Server.registerRequestContext。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 3)
public class RequestCtxFilter extends OncePerRequestFilter {

    private static final Pattern SESSION_PATH = Pattern.compile("/session/([^/]+)");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = stripPrefix(request.getRequestURI());
        return "/log".equals(path)
                || path.startsWith("/openapi")
                || path.startsWith("/doc");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String userId = resolveUserId(request);
        String userCode = resolveUserCode(request);
        String sessionId = resolveSessionId(request);
        RequestCtx.setCurrent(sessionId, userId, null);
        if (userCode != null && !userCode.isBlank()) {
            RequestCtx.setUserCode(userCode);
        }
        // 在数字空间 agent 绑定（会覆盖 InstanceContext 为 materialsRoot）之前，
        // 先把前端传入的会话目录捕获到 RequestCtx，供 env 提示与写入路径解析以"前端工作空间优先"使用。
        RequestCtx.captureSessionDirectory();
        try {
            filterChain.doFilter(request, response);
        } finally {
            RequestCtx.clear();
        }
    }

    private static String resolveUserId(HttpServletRequest request) {
        String raw = request.getHeader("X-Agentrt-User-Id");
        if (raw == null || raw.isBlank()) {
            raw = request.getParameter("userId");
        }
        if (raw == null || raw.isBlank()) return null;
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return raw;
        }
    }

    private static String resolveUserCode(HttpServletRequest request) {
        String raw = request.getHeader("X-Agentrt-User-Code");
        if (raw == null || raw.isBlank()) {
            raw = request.getParameter("userCode");
        }
        if (raw == null || raw.isBlank()) return null;
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return raw;
        }
    }

    private static String resolveSessionId(HttpServletRequest request) {
        Matcher matcher = SESSION_PATH.matcher(request.getRequestURI());
        if (matcher.find()) {
            return matcher.group(1);
        }
        String sid = request.getParameter("sessionID");
        if (sid == null || sid.isBlank()) sid = request.getParameter("sessionId");
        return (sid == null || sid.isBlank()) ? null : sid;
    }

    private static String stripPrefix(String uri) {
        if (uri == null) return "";
        return uri.startsWith("/agentrt") ? uri.substring("/agentrt".length()) : uri;
    }
}