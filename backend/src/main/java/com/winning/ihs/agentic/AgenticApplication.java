package com.winning.ihs.agentic;

import com.winning.ihs.agentrt.auto.configure.EnableAgentRT;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;

/**
 * Agentic 管理控制台启动类 — 嵌入式集成 agt2java runtime。
 * 排除 Spring AI OpenAI 全部 auto-configuration — agentrt 通过自己的
 * ChatModelFactory + agentrt.provider.* 管理 LLM 模型，不需要 Spring AI auto-config。
 * 排除 Spring Boot 默认 JPA auto-configuration — agentrt 通过自己的
 * AgentRTJpaAutoConfiguration 管理 JPA（PG），agentic 用 MyBatis-Plus（SQLite）。
 */
@SpringBootApplication(exclude = {
        HibernateJpaAutoConfiguration.class,
        JpaRepositoriesAutoConfiguration.class
})
@EnableAgentRT
public class AgenticApplication {
    public static void main(String[] args) {
        SpringApplication.run(AgenticApplication.class, args);
    }
}
