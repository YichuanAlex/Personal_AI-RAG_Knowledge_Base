package com.winning.ihs.agentrt.base.logger;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class McpLogRoutingTest {

    @BeforeEach
    void reloadLogbackConfig() throws Exception {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        context.reset();
        JoranConfigurator configurator = new JoranConfigurator();
        configurator.setContext(context);
        try (InputStream in = getClass().getResourceAsStream("/logback-spring.xml")) {
            assertThat(in).as("logback-spring.xml on classpath").isNotNull();
            configurator.doConfigure(in);
        }
    }

    @Test
    void mcpClientLoggersAreIsolatedToMcpFileAppender() {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();

        Logger mcpSdk = context.getLogger("com.winning.ihs.agentrt.core.mcpsdk");
        assertThat(mcpSdk.isAdditive()).isFalse();
        assertThat(appenderNames(mcpSdk)).containsExactly("MCP_FILE");

        Logger reconnect = context.getLogger("com.winning.ihs.agentrt.core.shedule.McpReconnectManager");
        assertThat(reconnect.isAdditive()).isFalse();
        assertThat(appenderNames(reconnect)).containsExactly("MCP_FILE");

        Logger mcpSdkLib = context.getLogger("io.modelcontextprotocol");
        assertThat(mcpSdkLib.isAdditive()).isFalse();
        assertThat(appenderNames(mcpSdkLib)).containsExactly("MCP_FILE");

        Logger reactorOps = context.getLogger("reactor.core.publisher.Operators");
        assertThat(reactorOps.isAdditive()).isFalse();
        assertThat(appenderNames(reactorOps)).containsExactly("MCP_FILE");
    }

    private static List<String> appenderNames(Logger logger) {
        List<String> names = new ArrayList<>();
        var it = logger.iteratorForAppenders();
        while (it.hasNext()) {
            names.add(it.next().getName());
        }
        return names;
    }
}
