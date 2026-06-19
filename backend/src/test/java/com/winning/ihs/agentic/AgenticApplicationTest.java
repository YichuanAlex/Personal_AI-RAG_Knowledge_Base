package com.winning.ihs.agentic;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 启动测试 — 验证 AgenticApplication + @EnableAgentRT 能成功启动。
 */
@SpringBootTest
class AgenticApplicationTest {

    @Test
    void contextLoads() {
        // 如果 Spring 上下文能成功加载，说明嵌入式 agentrt runtime 集成成功
    }
}
