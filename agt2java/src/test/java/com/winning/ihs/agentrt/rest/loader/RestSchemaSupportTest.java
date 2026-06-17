package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestParameter;
import com.winning.ihs.agentrt.rest.model.RestRequestBody;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestSchemaSupportTest {

    @Test
    void injectsTenancyIntoNestedDto() throws Exception {
        RestOperation op = new RestOperation(
                "part", "default", "/api/demo", "POST", "demo",
                "demo", "", List.of(), "", List.of(
                        new RestParameter("employeeInfoByExampleInputDTO", "body", true, "object", "")),
                new RestRequestBody(
                        "employeeInfoByExampleInputDTO",
                        "#/definitions/Dto",
                        Map.of("currentPage", Map.of("type", "integer"), "hospitalSOID", Map.of("type", "string")),
                        List.of("hospitalSOID"),
                        List.of("hospitalSOID"),
                        Map.of()),
                null);

        SessionRestAuthContext ctx = new SessionRestAuthContext();
        ctx.setBearerToken("Bearer test");
        ctx.setHospitalSoid("991797");
        ctx.setHospitalAreaId("area-1");
        ctx.setCurrentOrgId("org-1");

        String enriched = RestSchemaSupport.enrichBodyJson(
                "{\"employeeInfoByExampleInputDTO\":{\"currentPage\":1,\"pageSize\":10}}",
                true, op, ctx);

        assertThat(enriched).contains("\"hospitalSOID\":\"991797\"");
        assertThat(enriched).contains("\"currentPage\":1");
    }

    @Test
    void exampleBodyUsesSchemaNotPlaceholder() {
        RestOperation op = new RestOperation(
                "part", "default", "/api/demo", "POST", "demo",
                "demo", "", List.of(), "", List.of(),
                new RestRequestBody(
                        "employeeInfoByExampleInputDTO", null,
                        Map.of(
                                "currentPage", Map.of("type", "integer"),
                                "pageSize", Map.of("type", "integer"),
                                "hospitalSOID", Map.of("type", "string")),
                        List.of("hospitalSOID"),
                        List.of("hospitalSOID"),
                        Map.of()),
                null);

        Map<String, Object> example = RestSchemaSupport.exampleBody(op);
        @SuppressWarnings("unchecked")
        Map<String, Object> dto = (Map<String, Object>) example.get("employeeInfoByExampleInputDTO");
        assertThat(dto).containsKeys("currentPage", "pageSize", "hospitalSOID");
        assertThat(dto.get("hospitalSOID")).isEqualTo("<auto-from-rest-context>");
        assertThat(example.toString()).doesNotContain("field");
    }

    @Test
    void responseAdvisorAddsHintForEmptyData() {
        RestOperation op = new RestOperation(
                "part", "default", "/api/demo", "POST", "demo",
                "demo", "", List.of(), "", List.of(),
                new RestRequestBody("inputDTO", null, Map.of("hospitalSOID", Map.of("type", "string")),
                        List.of(), List.of("hospitalSOID"), Map.of()),
                null);
        String raw = "{\"success\":true,\"data\":[]}";
        String advised = RestCallResponseAdvisor.advise(raw, op, Map.of("inputDTO", Map.of("currentPage", 1)));
        assertThat(advised).contains("_agentHint");
        assertThat(advised).contains("hospitalSOID");
    }
}
