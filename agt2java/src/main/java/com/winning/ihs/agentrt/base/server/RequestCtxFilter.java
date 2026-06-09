package com.winning.ihs.agentrt.base.server;

import com.winning.ihs.agentrt.autoconfigure.AgentRTProperties;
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
    * 每个 HTTP 请求绑定 userId/sessionId
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 3)
public class RequestCtxFilter extends OncePerRequestFilter {

    private static final String LEGACY_GATEWAY_PREFIX = "/agentrt";
    private static final Pattern SESSION_PATH = Pattern.compile("/session/([^/]+)");

    private final AgentRTProperties agentRTProperties;

    public RequestCtxFilter(AgentRTProperties agentRTProperties) {
        this.agentRTProperties = agentRTProperties;
    }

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
        String sessionId = resolveSessionId(request);
        RequestCtx.setCurrent(sessionId, userId, null);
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

    private String resolveSessionId(HttpServletRequest request) {
        String path = stripPrefix(request.getRequestURI());
        Matcher matcher = SESSION_PATH.matcher(path);
        if (matcher.find()) {
            return matcher.group(1);
        }
        String sid = request.getParameter("sessionID");
        if (sid == null || sid.isBlank()) sid = request.getParameter("sessionId");
        return (sid == null || sid.isBlank()) ? null : sid;
    }

    private String stripPrefix(String uri) {
        if (uri == null) {
            return "";
        }
        String base = agentRTProperties.normalizedBasePath();
        if (!base.isEmpty() && uri.startsWith(base)) {
            String rest = uri.substring(base.length());
            return rest.isEmpty() ? "/" : rest;
        }
        // S3：网关仍带 /agentrt 前缀时兼容 strip
        if (uri.startsWith(LEGACY_GATEWAY_PREFIX)) {
            String rest = uri.substring(LEGACY_GATEWAY_PREFIX.length());
            return rest.isEmpty() ? "/" : rest;
        }
        return uri;
    }
}
