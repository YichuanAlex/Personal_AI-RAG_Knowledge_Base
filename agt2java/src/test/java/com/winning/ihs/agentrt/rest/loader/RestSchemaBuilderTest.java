package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestParameter;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestSchemaBuilderTest {

    @Test
    void usesBodyParamNameInsteadOfGenericBodyKey() {
        RestOperation op = new RestOperation("p", "g", "/api", "POST", "save", "", "",
                List.of(), "", List.of(
                new RestParameter("W-FLOW", "header", false, "string", "flow"),
                new RestParameter("inputDTO", "body", true, "object", "payload")));

        Map<String, Object> schema = RestSchemaBuilder.buildInputSchema(op);
        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");

        assertThat(properties).containsKeys("W-FLOW", "inputDTO");
        assertThat(properties).doesNotContainKey("body");
        assertThat(schema.get("required")).isEqualTo(List.of("inputDTO"));
    }
}
