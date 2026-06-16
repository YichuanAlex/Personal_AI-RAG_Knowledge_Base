package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestParameter;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestOperationHelpTest {

    @Test
    void buildHelpExposesGroupedParamsAndExample() {
        RestOperation op = new RestOperation("partition", "group", "/2154-81014-01", "POST", "op",
                "summary", "desc", List.of("tag"), "http://example", List.of(
                new RestParameter("W-FLOW", "header", false, "string", "flow"),
                new RestParameter("inputDTO", "body", true, "object", "payload")));

        Map<String, Object> help = RestOperationHelp.buildHelp(op, null);

        assertThat(help.get("headerParams")).isEqualTo(List.of("W-FLOW"));
        assertThat(help.get("bodyParam")).isEqualTo("inputDTO");
        assertThat(String.valueOf(help.get("argumentsHint"))).contains("HTTP headers");
        assertThat(String.valueOf(help.get("argumentsHint"))).contains("inputDTO");
        @SuppressWarnings("unchecked")
        Map<String, Object> example = (Map<String, Object>) help.get("exampleArguments");
        assertThat(example).containsKeys("W-FLOW", "inputDTO");
        assertThat(example.get("inputDTO")).isNotEqualTo(Map.of("field", "value"));
    }
}
