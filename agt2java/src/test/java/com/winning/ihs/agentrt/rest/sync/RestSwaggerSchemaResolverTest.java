package com.winning.ihs.agentrt.rest.sync;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestSwaggerSchemaResolverTest {

    @Test
    void resolvesBodyRefWithPropertiesAndTenancy() {
        Map<String, Object> definitions = new LinkedHashMap<>();
        definitions.put("EmployeeInfoByExampleInputDTO", Map.of(
                "type", "object",
                "required", List.of("hospitalSOID", "currentPage"),
                "properties", Map.of(
                        "currentPage", Map.of("type", "integer"),
                        "pageSize", Map.of("type", "integer"),
                        "hospitalSOID", Map.of("type", "string"),
                        "employeeName", Map.of("type", "string"))));

        Map<String, Object> doc = Map.of(
                "definitions", definitions,
                "paths", Map.of());

        Map<String, Object> param = Map.of(
                "name", "employeeInfoByExampleInputDTO",
                "in", "body",
                "required", true,
                "schema", Map.of("$ref", "#/definitions/EmployeeInfoByExampleInputDTO"));

        Map<String, Object> body = RestSwaggerSchemaResolver.resolveBodyParam(param, doc);

        assertThat(body.get("name")).isEqualTo("employeeInfoByExampleInputDTO");
        assertThat(body.get("schemaRef")).isEqualTo("#/definitions/EmployeeInfoByExampleInputDTO");
        @SuppressWarnings("unchecked")
        Map<String, Object> props = (Map<String, Object>) body.get("properties");
        assertThat(props).containsKeys("currentPage", "pageSize", "hospitalSOID", "employeeName");
        assertThat(body.get("required")).isEqualTo(List.of("hospitalSOID", "currentPage"));
        assertThat(body.get("tenancyFields")).isEqualTo(List.of("hospitalSOID"));
    }

    @Test
    void swaggerSummaryWritesCatalogV2RequestBody() {
        Map<String, Object> definitions = Map.of(
                "InputDTO", Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "currentPage", Map.of("type", "integer"),
                                "hospitalSOID", Map.of("type", "string"))));
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("swagger", "2.0");
        doc.put("definitions", definitions);
        doc.put("info", Map.of("title", "Demo"));
        doc.put("paths", Map.of("/api/v1/demo", Map.of("post", Map.of(
                "operationId", "demo-op",
                "summary", "demo",
                "parameters", List.of(Map.of(
                        "name", "inputDTO",
                        "in", "body",
                        "required", true,
                        "schema", Map.of("$ref", "#/definitions/InputDTO")))))));

        Map<String, Object> summary = RestSwaggerCatalogSync.swaggerSummary(doc);
        assertThat(summary.get("catalogVersion")).isEqualTo(2);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> ops = (List<Map<String, Object>>) summary.get("operations");
        assertThat(ops).hasSize(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> requestBody = (Map<String, Object>) ops.get(0).get("requestBody");
        assertThat(requestBody.get("name")).isEqualTo("inputDTO");
        assertThat(requestBody.get("properties")).isNotNull();
    }

    @Test
    void normalizesOperationIdSuffix() {
        assertThat(RestSwaggerSchemaResolver.normalizeOperationId("1140-8021-01_1"))
                .isEqualTo("1140-8021-01");
        assertThat(RestSwaggerSchemaResolver.normalizeOperationId("1140-8021-01"))
                .isEqualTo("1140-8021-01");
    }
}
