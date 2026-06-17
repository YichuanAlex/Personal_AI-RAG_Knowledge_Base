package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.Session;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MyBatis Mapper binding verification test for CP1.
 * Verifies that Mapper beans are properly injected and SQL queries execute without errors.
 */
@SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
@ActiveProfiles("local")
@Disabled("需要数据库连接")
class MapperBindingTest {

    @Autowired
    private SessionMapper sessionMapper;

    @Test
    void sessionMapperShouldBeInjected() {
        assertThat(sessionMapper).isNotNull();
    }

    @Test
    void shouldListSessionsWithoutError() {
        // listByUser requires userId and status parameters
        List<Session> sessions = sessionMapper.listByUser("test_user", 1);
        assertThat(sessions).isNotNull();
    }
}
