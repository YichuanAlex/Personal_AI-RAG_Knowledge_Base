package com.winning.ihs.agentrt.app.main;

import com.winning.ihs.agentrt.auto.configure.AgentRTEnvironmentInitializer;
import com.winning.ihs.agentrt.base.logger.LoggingBootstrap;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * AgentRT 应用入口类 — Spring Boot 启动器，启用定时任务调度。
 * <p>组件扫描、JPA 实体扫描由 {@link AgentRTAutoConfiguration} 按 {@code agentrt.store} 条件装配。
 */
@SpringBootApplication
@EnableScheduling
public class AgentRTApplication {

    public static void main(String[] args) {
        LoggingBootstrap.bootstrapLoggingConfig(args);
        SpringApplication app = new SpringApplication(AgentRTApplication.class);
        // 同模块 IDE/spring-boot:run 时 EPP/Initializer SPI 可能不触发，必须显式注册
        AgentRTEnvironmentInitializer.register(app);
        app.run(args);
    }
}