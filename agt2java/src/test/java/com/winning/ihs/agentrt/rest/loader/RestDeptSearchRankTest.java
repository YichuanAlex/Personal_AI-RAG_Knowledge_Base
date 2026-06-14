package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.find.bench.GoldenBatchExporter;
import com.winning.ihs.agentrt.find.bench.ProductionCatalogBench;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 全量 REST corpus 上科室歧义 query 的 TopK 断言 helper */
final class RestDeptSearchRankTest {

    private RestDeptSearchRankTest() {}

    static boolean dgspacePresent() {
        return ProductionCatalogBench.isDgspacePresent()
                && ProductionCatalogBench.isRestCatalogPresent();
    }

    static void assertDeptQueryRanksTop3(String query, String expectedPathFragment) throws IOException {
        List<RestToolInfo> tools = loadAllRestTools();
        RestFindSearch search = RestFindSearch.build(tools);
        List<RestToolInfo> hits = search.searchTools(query, 3);
        assertThat(hits)
                .as("query=%s top3", query)
                .isNotEmpty();
        boolean matched = hits.stream()
                .anyMatch(t -> t.path() != null
                        && t.path().toLowerCase().contains(expectedPathFragment.toLowerCase()));
        assertThat(matched)
                .as("query=%s top3 paths=%s", query,
                        hits.stream().map(RestToolInfo::path).toList())
                .isTrue();
    }

    private static List<RestToolInfo> loadAllRestTools() throws IOException {
        Path restRoot = ProductionCatalogBench.DSPACE_REST;
        List<String> partitions = GoldenBatchExporter.listPartitionCodes(restRoot);
        List<RestToolInfo> tools = new ArrayList<>();
        for (String code : partitions) {
            RestCatalogLoader.loadPartitionFromPath(restRoot.resolve(code), code).stream()
                    .map(RestGoldenBridge::fromOperation)
                    .forEach(tools::add);
        }
        return tools;
    }
}
