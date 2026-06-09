package com.winning.ihs.agentrt.autoconfigure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTStandaloneSmokeTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues(
                    "agentrt.enabled=true",
                    "agentrt.mode=standalone",
                    "agentrt.datasource.url=jdbc:postgresql://127.0.0.1:5432/test",
                    "agentrt.datasource.username=u",
                    "agentrt.datasource.password=p",
                    "agentrt.mcp-server.enabled=false"
            )
            .withConfiguration(AutoConfigurations.of(
                    AgentRTDataSourceAutoConfiguration.class,
                    AgentRTMyBatisAutoConfiguration.class
            ));

    @Test
    void standaloneAutoConfigurationsLoadWithoutSpringDatasource() {
        runner.run(context -> {
            assertThat(context).hasBean("agentrtDataSource");
            assertThat(context).hasBean("dataSource");
            assertThat(context).hasBean("agentrtSqlSessionFactory");
        });
    }
}
