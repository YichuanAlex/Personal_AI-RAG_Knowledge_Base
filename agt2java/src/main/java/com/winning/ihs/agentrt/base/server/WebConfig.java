package com.winning.ihs.agentrt.base.server;

import com.winning.ihs.agentrt.autoconfigure.AgentRTProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
    * Web MVC 全局配置
    * 允许所有来源和方法访问，支持前端开发调试和 API 调用
 */
@Configuration
@ConditionalOnProperty(prefix = "agentrt.web", name = "cors-enabled", havingValue = "true", matchIfMissing = true)
public class WebConfig implements WebMvcConfigurer {

    /**
        * 配置全局 CORS 映射 — 允许所有来源、所有常用 HTTP 方法的跨域请求
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
