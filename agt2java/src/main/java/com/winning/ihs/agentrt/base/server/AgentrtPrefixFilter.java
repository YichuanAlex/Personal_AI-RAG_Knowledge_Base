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
 * URL 前缀剥离 Filter（已禁用）。
 * <p>
 * 原设计：剥离请求中的 /agentrt 前缀，与 TS 版 Hono 后端 API_PREFIX 行为一致。
 * <p>
 * 禁用原因：{@link com.winning.ihs.agentrt.auto.configure.AgentRTWebMvcConfigurer}
 * 已通过 addPathPrefix("/agentrt") 给 Controller 注册了带前缀的路径，
 * 如果此 Filter 再剥掉前缀，DispatcherServlet 将找不到 Controller，
 * 导致全部 REST 请求落入 ResourceHttpRequestHandler 并报 NoResourceFoundException。
 * <p>
 * 当前路由方案（无需此 Filter）：
 * <ul>
 *   <li>开发：前端 /agentrt/session → Vite 代理不剥离 → 后端 /agentrt/session → Controller ✓</li>
 *   <li>生产：前端 /agentrt/session → 直接到达 → Controller /agentrt/session ✓</li>
 * </ul>
 *
 * @see com.winning.ihs.agentrt.auto.configure.AgentRTWebMvcConfigurer
 */
@Deprecated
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