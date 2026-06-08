package com.winning.ihs.agentrt.chat.core;

import com.winning.ihs.agentrt.chat.handler.ToolOutputText;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ToolOutputTextTest {

    @Test
    void extractsStdoutStderrFromBashJson() {
        String raw = "{\"exitCode\":0,\"stdout\":\"/Users/admin/proj\\n\",\"stderr\":\"\"}";
        assertEquals("/Users/admin/proj", ToolOutputText.fromToolResult("bash", raw));
    }

    @Test
    void usesNestedOutputField() {
        String raw = "{\"output\":\"hello\\nworld\",\"metadata\":{}}";
        assertEquals("hello\nworld", ToolOutputText.fromToolResult("bash", raw));
    }

    @Test
    void passesThroughPlainText() {
        assertEquals("plain", ToolOutputText.fromToolResult("bash", "plain"));
    }
}
