package com.winning.ihs.agentrt.auto.configure;

import com.winning.ihs.agentrt.base.action.RootController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = RootController.class)
@ContextConfiguration(classes = {
        RootController.class,
        AgentRTWebMvcConfigurer.class,
        AgentRTWebMvcConfigurerTest.MvcTestConfig.class
})
@TestPropertySource(properties = "agentrt.web.base-path=/agentrt")
class AgentRTWebMvcConfigurerTest {

    @Configuration
    @EnableConfigurationProperties(AgentRTProperties.class)
    static class MvcTestConfig {
    }

    @Autowired
    MockMvc mockMvc;

    @Test
    void pingUnderBasePath() throws Exception {
        mockMvc.perform(get("/agentrt/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("pong"));
    }

    @Test
    void pingWithoutBasePathNotFound() throws Exception {
        mockMvc.perform(get("/ping"))
                .andExpect(status().isNotFound());
    }
}
