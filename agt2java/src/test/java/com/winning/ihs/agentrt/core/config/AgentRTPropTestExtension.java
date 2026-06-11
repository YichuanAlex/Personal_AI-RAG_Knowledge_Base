package com.winning.ihs.agentrt.core.config;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * JUnit 扩展 — 确保 AgentRTProp.INSTANCE 在测试执行前已初始化。
 */
public class AgentRTPropTestExtension implements BeforeEachCallback {

    @Override
    public void beforeEach(ExtensionContext context) {
        AgentRTProp instance = AgentRTProp.INSTANCE;
    }
}