package com.winning.ihs.agentrt.app.main;

import com.winning.ihs.agentrt.autoconfigure.AgentRTEnvironmentInitializer;
import com.winning.ihs.agentrt.autoconfigure.EnableAgentRT;
import com.winning.ihs.agentrt.base.logger.LoggingBootstrap;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;

/**
    * AgentRT 应用入口类 — Spring Boot 启动器（S3 独立服务），启用定时任务调度
 */
@SpringBootApplication(exclude = {
        DataSourceAutoConfiguration.class,
        HibernateJpaAutoConfiguration.class,
        JpaRepositoriesAutoConfiguration.class
}, excludeName = {
        "org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration",
        "org.springframework.ai.model.openai.autoconfigure.OpenAiEmbeddingAutoConfiguration",
        "org.springframework.ai.model.openai.autoconfigure.OpenAiImageAutoConfiguration",
        "org.springframework.ai.model.openai.autoconfigure.OpenAiAudioSpeechAutoConfiguration",
        "org.springframework.ai.model.openai.autoconfigure.OpenAiAudioTranscriptionAutoConfiguration",
        "org.springframework.ai.model.openai.autoconfigure.OpenAiModerationAutoConfiguration"
})
@EnableAgentRT
@EntityScan("com.winning.ihs.agentrt.base.model")
public class AgentRTApplication {

    public static void main(String[] args) {
        LoggingBootstrap.bootstrapLoggingConfig(args);
        SpringApplication app = new SpringApplication(AgentRTApplication.class);
        AgentRTEnvironmentInitializer.register(app);
        app.run(args);
    }
}