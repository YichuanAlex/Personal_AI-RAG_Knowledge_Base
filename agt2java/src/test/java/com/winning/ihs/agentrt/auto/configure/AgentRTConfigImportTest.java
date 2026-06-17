package com.winning.ihs.agentrt.auto.configure;

import com.winning.ihs.agentrt.core.config.PropertiesFiles;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.core.io.ClassPathResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTConfigImportTest {

    @Test
    void defaultPropertiesContainBootstrapKeys() throws Exception {
        var resource = new ClassPathResource("agentrt/agentrt-default.properties");
        Properties p = PropertiesFiles.loadUtf8(resource);
        // spring.application.name 在 agentrt-standalone.properties 中，不在 default 中
        assertThat(p.getProperty("agentrt.enabled")).isEqualTo("true");
        assertThat(p.getProperty("spring.config.encoding")).isEqualTo("UTF-8");
    }

    @Test
    void environmentPostProcessorRegistrationIncludesConfigLoader() throws Exception {
        var ep = Path.of("src/main/resources/META-INF/spring/org.springframework.boot.env.EnvironmentPostProcessor");
        assertThat(Files.exists(ep)).isTrue();
        String content = Files.readString(ep);
        assertThat(content).contains("AgentRTConfigPostProcessor");
        assertThat(content).contains("AgentRTSpringAiPostProcessor");

        var init = Path.of("src/main/resources/META-INF/spring/org.springframework.context.ApplicationContextInitializer");
        assertThat(Files.readString(init)).contains("AgentRTEnvironmentInitializer");
    }

    @Test
    void defaultPropertiesBindsAgentrtPrefix() throws Exception {
        var resource = new ClassPathResource("agentrt/agentrt-default.properties");
        Properties p = PropertiesFiles.loadUtf8(resource);
        var source = new MapConfigurationPropertySource();
        p.forEach((k, v) -> source.put(String.valueOf(k), v));
        var enabled = new Binder(source).bind("agentrt.enabled", Boolean.class).orElse(false);
        assertThat(enabled).isTrue();
    }

    @Test
    void defaultPropertiesLoadUtf8ChineseValues() throws Exception {
        var resource = new ClassPathResource("agentrt/agentrt-default.properties");
        Properties p = PropertiesFiles.loadUtf8(resource);
        assertThat(p.getProperty("agentrt.provider.wxp-dashscope.name")).contains("通义");
    }
}
