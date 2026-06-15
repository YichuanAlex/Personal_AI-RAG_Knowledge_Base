package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ToolDiscoveryConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ToolSearchCacheTest {

    private ToolDiscoveryConfig original;

    @BeforeEach
    void save() {
        original = AgentRTProp.INSTANCE.getDiscovery();
        ToolSearchService.clearCacheForTest();
    }

    @AfterEach
    void restore() {
        AgentRTProp.INSTANCE.setDiscovery(original);
        ToolSearchService.clearCacheForTest();
    }

    @Test
    void cacheReturnsSamePayloadWithinTtl() {
        ToolDiscoveryConfig cfg = new ToolDiscoveryConfig();
        cfg.setCacheEnabled(true);
        cfg.setCacheTtlMs(60_000);
        AgentRTProp.INSTANCE.setDiscovery(cfg);

        String key = ToolSearchCache.buildKey("查询科室", null, null, 10, null);
        ToolSearchCache.put(key, "{\"count\":1}", cfg.getCacheTtlMs());

        assertThat(ToolSearchCache.get(key)).isEqualTo("{\"count\":1}");
    }

    @Test
    void cacheKeyDiffersByFamilyAndScope() {
        String base = ToolSearchCache.buildKey("query", null, null, 10, null);
        String rest = ToolSearchCache.buildKey("query", "rest", null, 10, null);
        String scoped = ToolSearchCache.buildKey("query", null, "gateway-winex-base", 10, null);
        assertThat(base).isNotEqualTo(rest);
        assertThat(base).isNotEqualTo(scoped);
    }
}
