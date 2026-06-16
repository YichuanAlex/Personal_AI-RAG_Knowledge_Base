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

class RestLogRoutingTest {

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
    void restLoggersAreIsolatedToRestFileAppender() {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();

        Logger restRoot = context.getLogger("com.winning.ihs.agentrt.rest");
        assertThat(restRoot.isAdditive()).isFalse();
        assertThat(appenderNames(restRoot)).containsExactly("REST_FILE");

        Logger restTools = context.getLogger("com.winning.ihs.agentrt.tools.rest");
        assertThat(restTools.isAdditive()).isFalse();
        assertThat(appenderNames(restTools)).containsExactly("REST_FILE");

        Logger restResolver = context.getLogger("com.winning.ihs.agentrt.chat.tools.RestToolResolver");
        assertThat(restResolver.isAdditive()).isFalse();
        assertThat(appenderNames(restResolver)).containsExactly("REST_FILE");

        Logger workspaceRest = context.getLogger("com.winning.ihs.agentrt.core.connector.WorkspaceRestService");
        assertThat(workspaceRest.isAdditive()).isFalse();
        assertThat(appenderNames(workspaceRest)).containsExactly("REST_FILE");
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
