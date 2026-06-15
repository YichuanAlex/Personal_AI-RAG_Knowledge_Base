package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.core.config.ToolDiscoveryConfig;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Federated 路由 golden — 验证业务 query 下 REST 优先于 MCP（即使 MCP 原始分更高）。
 */
class FederatedRoutingGoldenTest {

    private static final ToolDiscoveryConfig DEFAULT_CFG = defaultConfig();

    @Test
    void deptQueryPrefersRestWhenMcpScoresHigher() {
        assertTopFamily("查询科室列表", ToolFamily.REST, "gw__dept__queryDeptList", "mdt_query_dept_list");
    }

    @Test
    void doctorQueryPrefersRest() {
        assertTopFamily("查询医生列表", ToolFamily.REST, "gw__doctor__queryDoctorList", "mdt_query_doctor_list");
    }

    @Test
    void patientOrderQueryPrefersRest() {
        assertTopFamily("查询患者医嘱", ToolFamily.REST, "gw__order__queryOrders", "mdt_query_orders");
    }

    @Test
    void tushareQueryDoesNotBoostRestWithoutBusinessKeywords() {
        Map<ToolFamily, List<ToolSearchHit>> perFamily = new EnumMap<>(ToolFamily.class);
        perFamily.put(ToolFamily.MCP, List.of(hit(ToolFamily.MCP, "tushare_daily", 9.5, "daily")));
        perFamily.put(ToolFamily.REST, List.of(hit(ToolFamily.REST, "gw__misc__foo", 8.0, "foo")));

        List<ToolSearchHit> merged = ToolSearchMerger.merge("A股日线行情", perFamily, DEFAULT_CFG, 5);
        assertThat(merged.get(0).family()).isEqualTo(ToolFamily.MCP);
    }

    @Test
    void explicitFamilyFilterSkipsMergerCrossFamily() {
        Map<ToolFamily, List<ToolSearchHit>> perFamily = Map.of(
                ToolFamily.MCP, List.of(hit(ToolFamily.MCP, "only_mcp", 1.0, "mcpTool")));
        List<ToolSearchHit> merged = ToolSearchMerger.merge("查询科室", perFamily, DEFAULT_CFG, 5);
        assertThat(merged).hasSize(1);
        assertThat(merged.get(0).family()).isEqualTo(ToolFamily.MCP);
    }

    private static void assertTopFamily(String query, ToolFamily expectedFamily,
                                        String restKey, String mcpKey) {
        Map<ToolFamily, List<ToolSearchHit>> perFamily = new EnumMap<>(ToolFamily.class);
        perFamily.put(ToolFamily.REST, List.of(hit(ToolFamily.REST, restKey, 8.0, restKey)));
        perFamily.put(ToolFamily.MCP, List.of(hit(ToolFamily.MCP, mcpKey, 10.0, mcpKey)));

        List<ToolSearchHit> merged = ToolSearchMerger.merge(query, perFamily, DEFAULT_CFG, 5);
        assertThat(merged).isNotEmpty();
        assertThat(merged.get(0).family()).isEqualTo(expectedFamily);
        assertThat(merged.get(0).toolKey()).isEqualTo(expectedFamily == ToolFamily.REST ? restKey : mcpKey);
    }

    private static ToolDiscoveryConfig defaultConfig() {
        ToolDiscoveryConfig cfg = new ToolDiscoveryConfig();
        cfg.setRestBusinessBoost(0.15);
        cfg.setRrfK(60);
        return cfg;
    }

    private static ToolSearchHit hit(ToolFamily family, String key, double score, String title) {
        return new ToolSearchHit(family, key, score, title, "desc", Map.of());
    }
}
