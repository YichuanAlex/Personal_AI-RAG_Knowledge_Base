package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RestIntentRouterTest {

    @Test
    void detectsDeptListQuery() {
        assertThat(RestIntentRouter.isDeptListQuery("查询科室数量")).isTrue();
        assertThat(RestIntentRouter.isDeptListQuery("xxljob")).isFalse();
    }

    @Test
    void redirectsDirectPartitionDeptCall() {
        RestOperation op = new RestOperation(
                "winning-winex-ipt-pbc",
                "default",
                "/api/v1/cis/inpatient/dept/query/by_hospital_id",
                "POST",
                "41120-1012-01_1",
                "41120-1012-01:查询科室列表",
                "",
                java.util.List.of(),
                "",
                java.util.List.of());
        assertThat(RestIntentRouter.looksLikeDirectDeptListCall(op)).isTrue();
    }

    @Test
    void keepsGatewayDeptCall() {
        RestOperation op = new RestOperation(
                RestIntentRouter.GATEWAY_PARTITION,
                "mdt-common",
                "/api/v1/app_encounter_schedule/dept_list_by_schedule_empl_auth/query/by_example",
                "POST",
                "queryDeptListByScheduleEmplAuthUsingPOST",
                "查询科室列表",
                "",
                java.util.List.of(),
                "",
                java.util.List.of());
        assertThat(RestIntentRouter.looksLikeDirectDeptListCall(op)).isFalse();
    }
}
