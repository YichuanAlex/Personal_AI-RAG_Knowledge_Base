package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.core.config.ToolDiscoveryConfig;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ToolSearchMergerTest {

    @Test
    void mergePrefersRestForBusinessQueryWithBoost() {
        ToolDiscoveryConfig cfg = new ToolDiscoveryConfig();
        cfg.setRestBusinessBoost(0.5);
        cfg.setRrfK(60);

        Map<ToolFamily, List<ToolSearchHit>> perFamily = new EnumMap<>(ToolFamily.class);
        perFamily.put(ToolFamily.MCP, List.of(
                hit(ToolFamily.MCP, "mdt_query_dept", 10.0, "query_dept")));
        perFamily.put(ToolFamily.REST, List.of(
                hit(ToolFamily.REST, "gw__g__queryDept", 8.0, "queryDept")));

        List<ToolSearchHit> merged = ToolSearchMerger.merge("查询科室列表", perFamily, cfg, 5);

        assertThat(merged).isNotEmpty();
        assertThat(merged.get(0).family()).isEqualTo(ToolFamily.REST);
    }

    @Test
    void looksLikeRestBusinessQueryMatchesChineseKeywords() {
        assertThat(ToolSearchMerger.looksLikeRestBusinessQuery("查科室")).isTrue();
        assertThat(ToolSearchMerger.looksLikeRestBusinessQuery("weather today")).isFalse();
    }

    private static ToolSearchHit hit(ToolFamily family, String key, double score, String title) {
        return new ToolSearchHit(family, key, score, title, "desc", Map.of());
    }
}
