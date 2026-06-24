package com.winning.ihs.agentrt.auto.configure;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(AgentRTProperties.class)
@ConditionalOnProperty(prefix = "agentrt", name = "enabled", havingValue = "true", matchIfMissing = true)
@ComponentScan(
        basePackages = "com.winning.ihs.agentrt",
        excludeFilters = {
                @ComponentScan.Filter(
                        type = FilterType.ASSIGNABLE_TYPE,
                        classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class
                ),
                @ComponentScan.Filter(
                        type = FilterType.ANNOTATION,
                        classes = AutoConfiguration.class
                ),
                @ComponentScan.Filter(
                        type = FilterType.CUSTOM,
                        classes = AgentRTDiskStoreComponentExcludeFilter.class
                )
        }
)
public class AgentRTAutoConfiguration {
}
