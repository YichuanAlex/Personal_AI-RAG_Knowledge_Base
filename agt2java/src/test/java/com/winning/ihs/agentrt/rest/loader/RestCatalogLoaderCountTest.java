package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.testsupport.AgentRTPropTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class RestCatalogLoaderCountTest {

    private String originalRepoRoot;

    @BeforeEach
    void bindDgspace() {
        originalRepoRoot = AgentRTProp.INSTANCE.getDgSpace().getRepoRoot();
        Path dspace = AgentRTPropTestSupport.workspaceDgspaceOrThrow();
        AgentRTProp.INSTANCE.getDgSpace().setRepoRoot(dspace.toString());
    }

    @AfterEach
    void restoreDgspace() {
        AgentRTProp.INSTANCE.getDgSpace().setRepoRoot(originalRepoRoot);
    }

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
