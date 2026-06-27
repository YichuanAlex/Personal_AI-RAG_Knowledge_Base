package com.winning.ihs.agentrt.core.provider;

import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.api.OpenAiApi;

import static org.assertj.core.api.Assertions.assertThat;

class OpenAiIncrementalToolArgsStreamTest {

    @Test
    void parseSseDataLine_acceptsDataPrefix() {
        String line = """
                data: {"id":"x","choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{\\"path"}}]}}]}""";
        OpenAiApi.ChatCompletionChunk chunk = ToolArgsDeltaStream.parseSseDataLine(line);
        assertThat(chunk).isNotNull();
        assertThat(chunk.id()).isEqualTo("x");
    }

    @Test
    void parseSseDataLine_skipsDone() {
        assertThat(ToolArgsDeltaStream.parseSseDataLine("data: [DONE]")).isNull();
        assertThat(ToolArgsDeltaStream.parseSseDataLine("[DONE]")).isNull();
    }
}
