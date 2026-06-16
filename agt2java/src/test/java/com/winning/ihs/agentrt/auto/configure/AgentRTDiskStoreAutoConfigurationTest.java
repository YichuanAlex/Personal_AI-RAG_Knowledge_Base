package com.winning.ihs.agentrt.auto.configure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTDiskStoreAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    AgentRTDataSourceConfiguration.class,
                    AgentRTJpaAutoConfiguration.class,
                    AgentRTMyBatisConfiguration.class));

    @Test
    void diskStoreSkipsDataSourceEvenWhenJdbcUrlConfigured() {
        runner.withPropertyValues(
                        "agentrt.enabled=true",
                        "agentrt.store=disk",
                        "agentrt.datasource.url=jdbc:postgresql://localhost:5434/agentrt",
                        "agentrt.datasource.username=u",
                        "agentrt.datasource.password=p")
                .run(context -> {
                    assertThat(context).doesNotHaveBean("agentrtDataSource");
                    assertThat(context).doesNotHaveBean("entityManagerFactory");
                    assertThat(context).doesNotHaveBean("agentrtSqlSessionFactory");
                });
    }
}
