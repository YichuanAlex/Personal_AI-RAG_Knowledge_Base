package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.find.bench.ProductionCatalogBench;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RestSearchIntentBoostTest {

    @Test
    void detectsDeptListIntent() {
        assertThat(RestSearchIntentBoost.isDeptListIntent("有多少科室")).isTrue();
        assertThat(RestSearchIntentBoost.isDeptListIntent("帮我查询一下科室信息")).isTrue();
        assertThat(RestSearchIntentBoost.isDeptListIntent("科室列表 department")).isTrue();
        assertThat(RestSearchIntentBoost.isDeptListIntent("科室基数药领药")).isFalse();
        assertThat(RestSearchIntentBoost.isDeptListIntent("查询订单")).isFalse();
    }

    @Test
    void ranksAdminDepartmentHighest() {
        int admin = RestSearchIntentBoost.rankDeptListCandidate(
                "/api/v1/app_base_mdm/admin_department_tree/query/all_by_example",
                "行政科室列表(树形列表)",
                "queryadmindepartmentallbyexampleusingpost_1",
                "");
        int pharmacy = RestSearchIntentBoost.rankDeptListCandidate(
                "/api/v1/material_mdm/drug_storage_service/pharmacy/query/by_bu_org",
                "根据科室组织ID获取药房列表",
                "1100-6015-01_1",
                "");
        assertThat(admin).isGreaterThan(pharmacy);
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.rest.loader.RestDeptSearchRankTest#dgspacePresent")
    void ambiguousDeptQueriesPreferListApis() throws Exception {
        RestDeptSearchRankTest.assertDeptQueryRanksTop3("有多少科室", "admin_department_tree");
        RestDeptSearchRankTest.assertDeptQueryRanksTop3("科室信息查询", "admin_department");
        RestDeptSearchRankTest.assertDeptQueryRanksTop3("科室列表 department", "admin_department");
    }
}
