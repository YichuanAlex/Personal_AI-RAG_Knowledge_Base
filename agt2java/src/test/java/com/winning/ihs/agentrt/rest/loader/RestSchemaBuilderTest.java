package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestParameter;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestSchemaBuilderTest {

    @Test
    void buildInputSchemaMergesPathAndSwaggerParams() {
        RestOperation op = new RestOperation(
                "p1", "g1", "/api/items/{id}", "POST", "saveUsingPOST",
                "Save item", "", List.of(), "",
                List.of(
                        new RestParameter("id", "path", true, "string", "item id"),
                        new RestParameter("body", "body", true, "object", "payload"),
                        new RestParameter("W-FLOW", "header", false, "string", "flow header")));

        Map<String, Object> schema = RestSchemaBuilder.buildInputSchema(op);
        @SuppressWarnings("unchecked")
        Map<String, Object> props = (Map<String, Object>) schema.get("properties");
        assertThat(props).containsKeys("id", "body", "W-FLOW");
        assertThat(schema.get("required")).asList().contains("id", "body");
    }
}
