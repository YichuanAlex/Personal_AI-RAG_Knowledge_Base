package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestToolInfo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RestSearchIndexTest {

    @Test
    void searchRanksMatchingOperationHigher() {
        List<RestToolInfo> candidates = List.of(
                tool("p1", "g1", "deleteUserUsingDELETE", "/user/{id}", "DELETE", "Delete user"),
                tool("p1", "g1", "listOrdersUsingGET", "/orders", "GET", "Query inpatient orders")
        );
        List<RestToolInfo> hits = RestSearchIndex.search(candidates, "query orders", null, 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).operationId()).isEqualTo("listOrdersUsingGET");
    }

    @Test
    void searchFiltersByPartition() {
        List<RestToolInfo> candidates = List.of(
                tool("partition-a", "g", "opA", "/a", "GET", "alpha service"),
                tool("partition-b", "g", "opB", "/b", "GET", "beta service")
        );
        List<RestToolInfo> hits = RestSearchIndex.search(candidates, "service", "partition-b", 5);
        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).partitionCode()).isEqualTo("partition-b");
    }

    private static RestToolInfo tool(String partition, String group, String opId, String path,
                                     String method, String desc) {
        return new RestToolInfo(
                RestToolInfo.buildToolKey(partition, group, opId),
                partition, group, opId, path, method, desc, List.of("demo"));
    }
}
