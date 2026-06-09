package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestParameter;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestRequestBuilderTest {

    @Test
    void routesHeaderAndBodyForTypicalWinexPost() throws Exception {
        RestOperation op = operation("POST", "/2154-81014-01", List.of(
                param("W-FLOW", "header", false),
                param("X-DEBUG", "header", false),
                param("inputDTO", "body", true)));

        RestRequestBuilder.RequestParts parts = RestRequestBuilder.build(op, Map.of(
                "W-FLOW", "default",
                "X-DEBUG", "false",
                "inputDTO", Map.of("patientId", "123")));

        assertThat(parts.path()).isEqualTo("/2154-81014-01");
        assertThat(parts.headers()).containsEntry("W-FLOW", "default");
        assertThat(parts.headers()).containsEntry("X-DEBUG", "false");
        assertThat(parts.query()).isEmpty();
        assertThat(parts.bodyJson()).isEqualTo("{\"patientId\":\"123\"}");
    }

    @Test
    void acceptsBodyAliasKey() throws Exception {
        RestOperation op = operation("POST", "/api/save", List.of(param("inputDTO", "body", true)));

        RestRequestBuilder.RequestParts parts = RestRequestBuilder.build(op, Map.of(
                "body", Map.of("id", 1)));

        assertThat(parts.bodyJson()).isEqualTo("{\"id\":1}");
    }

    @Test
    void usesFlatObjectAsBodyWhenSingleBodyParam() throws Exception {
        RestOperation op = operation("POST", "/api/save", List.of(param("inputDTO", "body", true)));

        RestRequestBuilder.RequestParts parts = RestRequestBuilder.build(op, Map.of(
                "patientId", "123",
                "deptId", "456"));

        assertThat(parts.bodyJson()).contains("\"patientId\":\"123\"");
        assertThat(parts.bodyJson()).contains("\"deptId\":\"456\"");
        assertThat(parts.headers()).isEmpty();
    }

    @Test
    void routesQueryAndHeaderForGet() throws Exception {
        RestOperation op = operation("GET", "/api/items/{itemId}", List.of(
                param("itemId", "path", true),
                param("page", "query", false),
                param("X-DEBUG", "header", false)));

        RestRequestBuilder.RequestParts parts = RestRequestBuilder.build(op, Map.of(
                "itemId", "A1",
                "page", 2,
                "X-DEBUG", "false",
                "keyword", "abc"));

        assertThat(parts.path()).isEqualTo("/api/items/A1");
        assertThat(parts.headers()).containsEntry("X-DEBUG", "false");
        assertThat(parts.query()).containsEntry("page", 2);
        assertThat(parts.query()).containsEntry("keyword", "abc");
        assertThat(parts.hasBody()).isFalse();
    }

    @Test
    void appendQueryStringBuildsEncodedQuery() {
        String uri = RestRequestBuilder.appendQueryString("http://host/api", Map.of("a", "x y", "b", 1));
        assertThat(uri).startsWith("http://host/api?");
        assertThat(uri).contains("a=x+y");
        assertThat(uri).contains("b=1");
    }

    private static RestOperation operation(String method, String path, List<RestParameter> parameters) {
        return new RestOperation("partition", "group", path, method, "opId", "summary", "desc",
                List.of(), "http://example", parameters);
    }

    private static RestParameter param(String name, String in, boolean required) {
        return new RestParameter(name, in, required, "string", name);
    }
}
