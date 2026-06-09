package com.winning.ihs.agentrt.autoconfigure;

import com.zaxxer.hikari.HikariDataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = AgentRTMyBatisDataSourceTest.TestContext.class)
@TestPropertySource(properties = {
        "agentrt.enabled=true",
        "agentrt.datasource.url=jdbc:postgresql://127.0.0.1:5432/test",
        "agentrt.datasource.username=u",
        "agentrt.datasource.password=p"
})
class AgentRTMyBatisDataSourceTest {

    @Configuration
    @Import({AgentRTDataSourceAutoConfiguration.class, AgentRTMyBatisAutoConfiguration.class})
    static class TestContext {
    }

    @Autowired
    @Qualifier("agentrtSqlSessionFactory")
    SqlSessionFactory factory;

    @Test
    void sqlSessionFactoryUsesAgentrtDataSource() {
        assertThat(factory).isNotNull();
        assertThat(factory.getConfiguration().getEnvironment().getDataSource())
                .isInstanceOf(HikariDataSource.class);
    }
}
