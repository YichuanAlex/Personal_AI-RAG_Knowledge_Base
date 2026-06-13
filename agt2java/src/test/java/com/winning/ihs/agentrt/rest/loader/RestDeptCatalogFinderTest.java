package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.sync.RestCatalogSyncRunner;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class RestDeptCatalogFinderTest {

    @BeforeAll
    static void bootstrap() throws Exception {
        RestCatalogSyncRunner.bootstrapConfig(new String[]{"--spring.profiles.active=local"});
    }

    @Test
    void findsDeptListOperationInEncounterBasicPartition() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        Optional<RestOperation> op = RestDeptCatalogFinder.findDeptQueryOperation(
                props, "winning-winex-encounter-basic-aaio");
        assertThat(op).isPresent();
        assertThat(op.get().path()).contains("dept_list_by_schedule_empl_auth/query/by_example");
        assertThat(op.get().summary()).contains("科室");
    }

    @Test
    void buildGatewayUrlUsesPartitionPrefix() {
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
