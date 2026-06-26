package com.winning.ihs.agentrt.chat.handler;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class ToolChunkHandlerMergeTest {

    @Test
    void mergeToolArgsRaw_appendsDeltaFragments() throws Exception {
        Method m = ToolChunkHandler.class.getDeclaredMethod("mergeToolArgsRaw", String.class, String.class);
        m.setAccessible(true);
        assertThat(m.invoke(null, "", "{\"path\"")).isEqualTo("{\"path\"");
        assertThat(m.invoke(null, "{\"path\"", ":\"/tmp\"")).isEqualTo("{\"path\":\"/tmp\"");
    }

    @Test
    void mergeToolArgsRaw_acceptsCumulativePrefix() throws Exception {
        Method m = ToolChunkHandler.class.getDeclaredMethod("mergeToolArgsRaw", String.class, String.class);
        m.setAccessible(true);
        String partial = "{\"path\":\"/tmp/a.md\",\"content\":\"hello";
        String cumulative = partial + " world\"}";
        assertThat(m.invoke(null, partial, cumulative)).isEqualTo(cumulative);
    }
}
