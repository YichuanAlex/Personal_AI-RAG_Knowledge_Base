package com.winning.ihs.agentrt.app.main;

import com.winning.ihs.agentrt.base.logger.LoggingBootstrap;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
    * AgentRT 应用入口类 — Spring Boot 启动器，启用定时任务调度
 */
@SpringBootApplication
@ComponentScan("com.winning.ihs.agentrt")
@EntityScan("com.winning.ihs.agentrt.base.model")
@EnableScheduling
public class AgentRTApplication {

    public static void main(String[] args) {
        LoggingBootstrap.bootstrapLoggingConfig(args);
        SpringApplication.run(AgentRTApplication.class, args);
    }
}