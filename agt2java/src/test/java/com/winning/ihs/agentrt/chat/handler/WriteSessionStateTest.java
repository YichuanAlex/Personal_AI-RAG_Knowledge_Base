package com.winning.ihs.agentrt.chat.handler;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WriteSessionStateTest {

    @AfterEach
    void tearDown() {
        WriteSessionState.clear("ses_test");
    }

    @Test
    void resolveActionPathFallsBackToSessionForWriteContent() {
        WriteSessionState.set("ses_test", "out/report.md", "/tmp/out/report.md");
        String path = WriteSessionState.resolveActionPath(
                "write_content", "ses_test", Map.of("content", "# hi"));
        assertThat(path).isEqualTo("out/report.md");
    }

    @Test
    void resolveActionPathPrefersInputPath() {
        WriteSessionState.set("ses_test", "out/report.md", "/tmp/out/report.md");
        String path = WriteSessionState.resolveActionPath(
                "write_begin", "ses_test", Map.of("path", "other.md"));
        assertThat(path).isEqualTo("other.md");
    }
}
