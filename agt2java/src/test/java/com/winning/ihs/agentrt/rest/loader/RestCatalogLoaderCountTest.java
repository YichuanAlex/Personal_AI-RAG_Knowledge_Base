package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Disabled("REST集成测试，依赖dgspace环境")
class RestCatalogLoaderCountTest {

    @Test
    void countPartitionOperationsReadsHeaderOnly() {
        int count = RestCatalogLoader.countPartitionOperations(
                AgentRTProp.INSTANCE, "winning-winex-bmts-integration-aaio");
        assertThat(count).isGreaterThan(0);
    }

    @Test
    void readOperationCountHeaderFromFixture() throws Exception {
        var path = java.nio.file.Path.of("src/test/resources/rest-fixtures/sample.catalog.json");
        assertThat(RestCatalogLoader.readOperationCountHeader(path)).isEqualTo(2);
    }
}
