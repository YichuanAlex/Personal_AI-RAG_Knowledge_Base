package com.winning.ihs.agentrt.auto.configure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.ConfigurableEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTDataSourceFromDefaultsTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(context -> {
                ConfigurableEnvironment env = context.getEnvironment();
                new AgentRTConfigPostProcessor().postProcessEnvironment(env, new SpringApplication());
            })
            .withPropertyValues("spring.profiles.active=lxl")
            .withConfiguration(AutoConfigurations.of(AgentRTDataSourceConfiguration.class));

    @Test
    void createsDataSourceFromClasspathAgentrtDefaultsWithoutDevProfiles() {
        runner.run(context -> {
            assertThat(context.getEnvironment().getProperty("agentrt.datasource.url"))
                    .isEqualTo("jdbc:postgresql://127.0.0.1:5432/agserver");
            assertThat(context).hasBean("agentrtDataSource");
        });
    }
}
