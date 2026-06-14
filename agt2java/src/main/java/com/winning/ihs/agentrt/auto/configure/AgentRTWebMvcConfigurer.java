package com.winning.ihs.agentrt.auto.configure;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class AgentRTWebMvcConfigurer implements WebMvcConfigurer {

    private final AgentRTProperties properties;

    public AgentRTWebMvcConfigurer(AgentRTProperties properties) {
        this.properties = properties;
    }

    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        String prefix = properties.normalizedBasePath();
        if (prefix.isEmpty()) {
            return;
        }
        configurer.addPathPrefix(prefix, c ->
                c.getPackageName().startsWith("com.winning.ihs.agentrt.base.action")
                        || c.getPackageName().startsWith("com.winning.ihs.agentrt.base.server")
        );
    }
}
