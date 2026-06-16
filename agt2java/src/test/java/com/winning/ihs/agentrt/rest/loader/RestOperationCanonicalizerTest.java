package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestParameter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RestOperationCanonicalizerTest {

    @Test
    void dedupesSameOperationAcrossGroups() {
        RestOperation defaultOp = new RestOperation(
                "winning-winex-person-basic-aaio", "default",
                "/api/v1/person_mdm/employee_info/query/by_Example", "POST",
                "1140-8021-01_1", "summary", "", List.of(), "", List.of());
        RestOperation namedOp = new RestOperation(
                "winning-winex-person-basic-aaio", "winning-winex-person",
                "/api/v1/person_mdm/employee_info/query/by_Example", "POST",
                "1140-8021-01", "summary", "", List.of(), "", List.of());

        List<RestOperation> canonical = RestOperationCanonicalizer.dedupe(List.of(defaultOp, namedOp));
        assertThat(canonical).hasSize(1);
        assertThat(canonical.get(0).swaggerGroup()).isEqualTo("default");
        assertThat(canonical.get(0).effectiveToolKey())
                .isEqualTo("winning-winex-person-basic-aaio__default__1140-8021-01_1");

        var aliases = RestOperationCanonicalizer.aliasMap(List.of(defaultOp, namedOp));
        assertThat(aliases).containsKey("winning-winex-person-basic-aaio__winning-winex-person__1140-8021-01");
    }
}
