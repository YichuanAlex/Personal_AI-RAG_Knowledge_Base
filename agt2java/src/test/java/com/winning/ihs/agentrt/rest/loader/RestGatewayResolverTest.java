package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RestGatewayResolverTest {

    @Test
    void resolvesScheduleOutpatientPrefix() {
        assertThat(RestGatewayResolver.resolveBaseUrl(
                "http://127.0.0.1:8094",
                "/api/v1/app_encounter_schedule/dept_list_by_schedule_empl_auth/query/by_example"))
                .contains("http://127.0.0.1:8094/schedule-outpatient");
    }

    @Test
    void returnsEmptyWhenGatewayUnset() {
        assertThat(RestGatewayResolver.resolveBaseUrl("", "/api/v1/app_encounter_schedule/x"))
                .isEmpty();
    }
}
