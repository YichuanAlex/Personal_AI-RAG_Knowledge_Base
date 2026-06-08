package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestToolInfo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RestPartitionSearchIndexTest {

    @Test
    void invertedIndexFindsRelevantOperation() {
        List<RestToolInfo> tools = List.of(
                tool("p", "g", "deleteUser", "/user", "DELETE", "Delete user"),
                tool("p", "g", "listOrders", "/orders", "GET", "Query inpatient orders"));
        RestPartitionSearchIndex index = RestPartitionSearchIndex.build(tools);

        List<RestToolInfo> hits = index.search("query orders", 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).operationId()).isEqualTo("listOrders");
    }

    private static RestToolInfo tool(String partition, String group, String opId, String path,
                                     String method, String desc) {
        return new RestToolInfo(
                RestToolInfo.buildToolKey(partition, group, opId),
                partition, group, opId, path, method, desc, List.of("demo"));
    }
}
