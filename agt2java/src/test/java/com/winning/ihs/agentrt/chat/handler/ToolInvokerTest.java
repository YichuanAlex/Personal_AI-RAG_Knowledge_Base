package com.winning.ihs.agentrt.chat.handler;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ToolInvokerTest {

    @Test
    void parseResultMapParsesJsonObject() {
        Map<String, Object> parsed = ToolInvoker.parseResultMap("{\"title\":\"Loaded skill\",\"metadata\":{\"dir\":\"/tmp/skills/a\"}}");
        assertThat(parsed).isNotNull();
        assertThat(parsed.get("title")).isEqualTo("Loaded skill");
    }

    @Test
    void extractResultMetadataReturnsMapWhenPresent() {
        Map<String, Object> parsed = ToolInvoker.parseResultMap("{\"metadata\":{\"name\":\"mdt-admission\",\"dir\":\"/tmp/skills/mdt-admission\"}}");
        Map<String, Object> metadata = ToolInvoker.extractResultMetadata(parsed);
        assertThat(metadata).isNotNull();
        assertThat(metadata).containsEntry("name", "mdt-admission");
        assertThat(metadata).containsEntry("dir", "/tmp/skills/mdt-admission");
    }

    @Test
    void extractResultErrorReturnsMessageWhenPresent() {
        Map<String, Object> parsed = ToolInvoker.parseResultMap(
                "{\"error\":\"Plan 模式生成待办前，需先调用 question\"}");
        assertThat(ToolInvoker.extractResultError(parsed)).contains("Plan 模式");
    }

    @Test
    void extractResultErrorReturnsNullForSuccessPayload() {
        Map<String, Object> parsed = ToolInvoker.parseResultMap(
                "{\"title\":\"2 todos\",\"metadata\":{\"todos\":[]}}");
        assertThat(ToolInvoker.extractResultError(parsed)).isNull();
    }

    @Test
    void extractResultOutputPrefersOutputField() {
        Map<String, Object> parsed = ToolInvoker.parseResultMap("{\"output\":\"skill content text\",\"stdout\":\"ignored\"}");
        String output = ToolInvoker.extractResultOutput(parsed, "fallback");
        assertThat(output).isEqualTo("skill content text");
    }
}
