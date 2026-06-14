package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import com.winning.ihs.agentrt.rest.sync.RestCatalogSyncRunner;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RestGatewayUrlBuilderTest {

    @BeforeAll
    static void bootstrap() throws Exception {
        RestCatalogSyncRunner.bootstrapConfig(new String[]{"--spring.profiles.active=local"});
    }

    @Test
    void resolveHostRootFromHostOnlyUrl() {
        assertThat(RestGatewayUrlBuilder.resolveHostRoot("http://172.17.1.102/"))
                .isEqualTo("http://172.17.1.102");
        assertThat(RestGatewayUrlBuilder.resolveHostRoot("http://172.17.1.102"))
                .isEqualTo("http://172.17.1.102");
    }

    @Test
    void resolveHostRootFromLegacyPortalUrl() {
        assertThat(RestGatewayUrlBuilder.resolveHostRoot("http://172.16.7.105/base"))
                .isEqualTo("http://172.16.7.105");
    }

    @Test
    void normalizeLoginUrlFixesTripleSlash() {
        assertThat(RestGatewayUrlBuilder.normalizeLoginUrl("http:///172.17.1.102/base"))
                .isEqualTo("http://172.17.1.102/base");
        assertThat(RestGatewayUrlBuilder.resolveHostRoot("http:///172.17.1.102/"))
                .isEqualTo("http://172.17.1.102");
    }

    @Test
    void resolvePortalBase() {
        assertThat(RestGatewayUrlBuilder.resolvePortalBase("http://172.17.1.102/"))
                .isEqualTo("http://172.17.1.102/base");
        assertThat(RestGatewayUrlBuilder.resolvePortalBase("http://172.16.7.105/base"))
                .isEqualTo("http://172.16.7.105/base");
    }

    @Test
    void buildGatewayUrlFromHostOnlyLoginUrl() {
        var partitions = RestPartitionLoader.loadAll(AgentRTProp.INSTANCE);
        var partition = partitions.get("winning-winex-encounter-basic-aaio");
        assertThat(partition).isNotNull();
        String url = RestGatewayUrlBuilder.buildForPartition(
                "http://172.16.7.105",
                partition,
                "/api/v1/app_encounter_schedule/dept_list_by_schedule_empl_auth/query/by_example");
        assertThat(url).isEqualTo(
                "http://172.16.7.105/schedule-outpatient/api/v1/app_encounter_schedule/dept_list_by_schedule_empl_auth/query/by_example");
    }

    @Test
    void buildGatewayUrlFromLegacyLoginUrl() {
        var partitions = RestPartitionLoader.loadAll(AgentRTProp.INSTANCE);
        var partition = partitions.get("winning-winex-encounter-basic-aaio");
        assertThat(partition).isNotNull();
        String url = RestGatewayUrlBuilder.buildForPartition(
                "http://172.16.7.105/base",
                partition,
                "/api/v1/app_encounter_schedule/dept_list_by_schedule_empl_auth/query/by_example");
        assertThat(url).isEqualTo(
                "http://172.16.7.105/schedule-outpatient/api/v1/app_encounter_schedule/dept_list_by_schedule_empl_auth/query/by_example");
    }
}
