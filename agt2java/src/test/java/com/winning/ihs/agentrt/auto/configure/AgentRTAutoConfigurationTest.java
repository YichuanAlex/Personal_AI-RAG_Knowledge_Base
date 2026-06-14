package com.winning.ihs.agentrt.auto.configure;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = AgentRTAutoConfigurationTest.MinimalStarterContext.class)
@ActiveProfiles("test")
class AgentRTAutoConfigurationTest {

    @Configuration
    @EnableConfigurationProperties(AgentRTProperties.class)
    @Import(AgentRTPropBridge.class)
    static class MinimalStarterContext {
    }

    @Autowired
    AgentRTProperties properties;

    @Test
    void starterPropertiesAndBridgeLoad() {
        assertThat(properties.isEnabled()).isTrue();
        assertThat(properties.getStore()).isEqualTo("disk");
    }

    @Test
    void autoConfigurationRegisteredInImportsFile() throws Exception {
        Path imports = Path.of("src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports");
        assertThat(Files.exists(imports)).isTrue();
        String content = Files.readString(imports);
        assertThat(content).contains("com.winning.ihs.agentrt.auto.configure.AgentRTAutoConfiguration");
    }
}
