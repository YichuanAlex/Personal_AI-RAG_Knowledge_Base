package com.winning.ihs.agentic;

import com.winning.ihs.agentrt.auto.configure.EnableAgentRT;
import org.mybatis.spring.boot.autoconfigure.MybatisAutoConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Agentic 管理控制台启动类 — 嵌入式集成 agt2java runtime。
 * 排除 MybatisAutoConfiguration 以避免与 agentrt 独立 DataSource 冲突，
 * 在 SQLiteConfig 中为 agentic 管理数据手动配置 MyBatis。
 */
@SpringBootApplication(exclude = {MybatisAutoConfiguration.class})
@EnableAgentRT
public class AgenticApplication {
    public static void main(String[] args) {
        SpringApplication.run(AgenticApplication.class, args);
    }
}
