package com.winning.ihs.agentrt.autoconfigure;

import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * 在 Context refresh（AutoConfiguration 条件评估）之前加载 {@code agentrt/*.properties}。
 * <p>
 * S3 同模块启动时 {@link org.springframework.boot.env.EnvironmentPostProcessor} SPI 可能不生效；
 * S1 依赖 jar 场景下 EPP 与 Initializer 可并存，内部对 PropertySource 做幂等保护。
 */
public final class AgentRTEnvironmentInitializer
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        applyAgentRtEnvironment(context.getEnvironment());
    }

    /** 供 {@link com.winning.ihs.agentrt.app.main.AgentRTApplication} 等同模块入口显式注册 */
    public static void applyAgentRtEnvironment(ConfigurableEnvironment environment) {
        System.err.println("[AgentRT-Init] applyAgentRtEnvironment invoked");
        AgentRTConfigEnvironmentPostProcessor.loadAgentRtProperties(environment);
        System.err.println("[AgentRT-Init] loadAgentRtProperties done, calling SpringAI bridge");
        new AgentRTSpringAiEnvironmentPostProcessor().postProcessEnvironment(environment, null);
        System.err.println("[AgentRT-Init] SpringAI bridge done");
    }

    public static void register(SpringApplication application) {
        application.addInitializers(new AgentRTEnvironmentInitializer());
    }

    private AgentRTEnvironmentInitializer() {
    }
}
