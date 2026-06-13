package com.winning.ihs.agentrt.base.server;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestAuthIngressSync;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 会话相关请求：从 Cookie / Authorization 同步 REST 登录态到运行时 cache。
 * 须在 {@link RequestCtxFilter} 之后、业务 Controller 与 async submit 之前执行。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 4)
public class RestAuthIngressFilter extends OncePerRequestFilter {

    private static final Pattern SESSION_PATH = Pattern.compile("/session/([^/]+)");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!AgentRTProp.INSTANCE.getRest().getAuth().getIngress().isActive()) {
            return true;
        }
        String path = stripPrefix(request.getRequestURI());
        return !path.contains("/session/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String sessionId = resolveSessionId(request);
        if (sessionId != null && !sessionId.isBlank()) {
            RestAuthIngressSync.syncIfPresent(request, sessionId);
        }
        filterChain.doFilter(request, response);
    }

    private static String resolveSessionId(HttpServletRequest request) {
        Matcher matcher = SESSION_PATH.matcher(request.getRequestURI());
        if (matcher.find()) {
            return matcher.group(1);
        }
        String sid = request.getParameter("sessionID");
        if (sid == null || sid.isBlank()) {
            sid = request.getParameter("sessionId");
        }
        return (sid == null || sid.isBlank()) ? null : sid;
    }

    private static String stripPrefix(String uri) {
        if (uri == null) {
            return "";
        }
        return uri.startsWith("/agentrt") ? uri.substring("/agentrt".length()) : uri;
    }
}
