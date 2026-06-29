package com.winning.ihs.agentic.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({GitDspaceSyncProperties.class, WincodeLocalProperties.class})
public class GitDspaceSyncConfig {
}
