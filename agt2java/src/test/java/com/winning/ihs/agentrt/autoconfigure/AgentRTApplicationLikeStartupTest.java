package com.winning.ihs.agentrt.autoconfigure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTApplicationLikeStartupTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(ctx -> AgentRTEnvironmentInitializer.applyAgentRtEnvironment(ctx.getEnvironment()))
            .withPropertyValues("spring.profiles.active=lxl")
            .withConfiguration(AutoConfigurations.of(
                    AgentRTDataSourceAutoConfiguration.class,
                    AgentRTMyBatisAutoConfiguration.class));

    @Test
    void classpathAgentrtDefaultsEnableDataSourceAndMyBatisWithoutDevProfiles() {
        runner.run(context -> {
            assertThat(context.getEnvironment().getProperty("agentrt.datasource.url")).isNotBlank();
            assertThat(context).hasBean("agentrtDataSource");
            assertThat(context).hasBean("agentrtSqlSessionFactory");
        });
    }
}
