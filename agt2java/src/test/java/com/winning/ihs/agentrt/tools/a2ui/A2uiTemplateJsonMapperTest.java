package com.winning.ihs.agentrt.tools.a2ui;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiTemplateJsonMapperTest {

    @Test
    void preservesNumericTypesUnlikeHostWriteNumbersAsStrings() throws Exception {
        ObjectNode out = A2uiTemplateJsonMapper.createObjectNode();
        ObjectNode content = A2uiTemplateJsonMapper.createObjectNode();
        content.put("size", 16);
        content.put("columnGap", 12);
        out.set("content", content);

        String json = A2uiTemplateJsonMapper.writeValueAsString(out);
        assertThat(json).contains("\"size\":16");
        assertThat(json).doesNotContain("\"size\":\"16\"");

        ObjectMapper hostileHost = JsonMapper.builder()
                .enable(JsonGenerator.Feature.WRITE_NUMBERS_AS_STRINGS)
                .build();
        String hostileJson = hostileHost.writeValueAsString(
                hostileHost.readTree(json));
        assertThat(hostileJson).contains("\"size\":\"16\"");
    }
}
