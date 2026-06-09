package com.winning.ihs.agentrt.autoconfigure;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = AgentRTDataSourceAutoConfigurationTest.TestContext.class)
@TestPropertySource(properties = {
        "agentrt.enabled=true",
        "agentrt.datasource.url=jdbc:postgresql://127.0.0.1:5432/test",
        "agentrt.datasource.username=u",
        "agentrt.datasource.password=p"
})
class AgentRTDataSourceAutoConfigurationTest {

    @Configuration
    @Import(AgentRTDataSourceAutoConfiguration.class)
    static class TestContext {
    }

    @Autowired
    @Qualifier("agentrtDataSource")
    DataSource ds;

    @Autowired
    @Qualifier("dataSource")
    DataSource primary;

    @Test
    void createsAgentrtDataSourceBean() {
        assertThat(ds).isNotNull();
        assertThat(ds).isInstanceOf(HikariDataSource.class);
        assertThat(((HikariDataSource) ds).getJdbcUrl()).contains("5432/test");
    }

    @Test
    void exposesPrimaryAliasWhenNoOtherDataSource() {
        assertThat(primary).isSameAs(ds);
    }
}
