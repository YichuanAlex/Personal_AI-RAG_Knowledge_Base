package com.winning.ihs.agentrt.mcp.server;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.mcp.conn.BuiltinMcpIds;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** 内置 MCP HTTP 端点：从请求头恢复会话 ID，供工具读取会话级凭据。 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class BuiltinMcpSessionFilter extends OncePerRequestFilter {

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path == null) {
            return true;
        }
        for (String id : BuiltinMcpIds.ALL) {
            if (path.endsWith(BuiltinMcpIds.endpointPath(id)) || path.contains(BuiltinMcpIds.endpointPath(id) + "/")) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String sessionId = request.getHeader(BuiltinMcpReqtContext.SESSION_HEADER);
        if (sessionId == null || sessionId.isBlank()) {
            sessionId = RequestCtx.currentSessionId();
        }
        BuiltinMcpReqtContext.setSessionId(sessionId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            BuiltinMcpReqtContext.clear();
        }
    }
}
