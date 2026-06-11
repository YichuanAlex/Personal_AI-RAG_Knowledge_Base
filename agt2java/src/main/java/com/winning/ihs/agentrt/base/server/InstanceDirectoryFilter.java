package com.winning.ihs.agentrt.base.server;

import com.winning.ihs.agentrt.core.project.InstanceContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 每个 HTTP 请求绑定智能体工作目录 — 对齐 TS {@code Server.registerRequestContext}。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class InstanceDirectoryFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        // 从请求参数中解析智能体工作目录
        String directory = InstanceContext.resolveFromRequest(request);
        if (directory != null) {
            // 将工作目录绑定到当前线程上下文
            InstanceContext.set(directory);
        }
        try {
            // 继续过滤器链
            filterChain.doFilter(request, response);
        } finally {
            // 请求结束后清理线程上下文，防止线程复用时的上下文泄露
            InstanceContext.clear();
        }
    }
}
