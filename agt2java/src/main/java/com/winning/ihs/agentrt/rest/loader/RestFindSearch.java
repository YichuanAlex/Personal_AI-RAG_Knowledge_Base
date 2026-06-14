package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.List;

/** REST 生产 find 管道封装 — 对应 RestPartitionSearchIndex + P-OPT。 */
public final class RestFindSearch {

    private final RestPartitionSearchIndex index;

    private RestFindSearch(RestPartitionSearchIndex index) {
        this.index = index;
    }

    public static RestFindSearch build(List<RestToolInfo> tools) {
        return new RestFindSearch(RestPartitionSearchIndex.build(tools));
    }

    public void prepare() {
        // index built eagerly in build()
    }

    public List<SearchResult> search(String query, int topK) {
        return index.searchScored(query, topK).stream()
                .map(s -> new SearchResult(toDocument(s.info()), s.score()))
                .toList();
    }

    public List<RestToolInfo> searchTools(String query, int topK) {
        return index.search(query, topK);
    }

    private static SearchDocument toDocument(RestToolInfo info) {
        return RestSearchDocumentAdapter.toDocument(info);
    }
}
