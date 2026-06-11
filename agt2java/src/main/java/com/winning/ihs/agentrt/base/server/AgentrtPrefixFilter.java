package com.winning.ihs.agentrt.base.server;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * URL 前缀剥离 Filter：与 TS 版 Hono 后端 API_PREFIX="/agentrt" 行为一致。
 * <p>
 * TS 版在 Server 入口层剥离 /agentrt 后内部路由不带前缀（如 /session、/config）。
 * Vite 代理默认也剥离 /agentrt 前缀后转发。
 * 本 Filter 对两种路径都兼容：
 * - /session（Vite 代理已剥离）→ 不变 → 匹配 Controller /session
 * - /agentrt/session（直接访问）→ 剥离前缀 → 变成 /session → 匹配 Controller /session
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class AgentrtPrefixFilter extends OncePerRequestFilter {

    /** 需要剥离的 URL 前缀常量 */
    private static final String PREFIX = "/agentrt";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        // 获取当前请求的 URI
        String uri = request.getRequestURI();

        if (uri.startsWith(PREFIX)) {
            // 剥离 /agentrt 前缀，保留后面部分
            String newUri = uri.substring(PREFIX.length());
            if (newUri.isEmpty()) {
                newUri = "/";
            }
            filterChain.doFilter(new StripPrefixRequestWrapper(request, newUri), response);
        } else {
            filterChain.doFilter(request, response);
        }
    }

    /**
     * 重写 request URI 的 Wrapper，让 DispatcherServlet 用剥离后的路径匹配 Controller。
     */
    private static class StripPrefixRequestWrapper extends HttpServletRequestWrapper {

        // 剥离前缀后重新构建的 URI
        private final String newUri;

        StripPrefixRequestWrapper(HttpServletRequest request, String newUri) {
            super(request);
            this.newUri = newUri;
        }

        @Override
        public String getRequestURI() {
            return newUri;
        }

        @Override
        public StringBuffer getRequestURL() {
            StringBuffer url = super.getRequestURL();
            String oldUri = super.getRequestURI();
            int idx = url.length() - oldUri.length();
            url.replace(idx, url.length(), newUri);
            return url;
        }

        @Override
        public String getServletPath() {
            return newUri;
        }

        @Override
        public String getPathInfo() {
            return null;
        }
    }
}