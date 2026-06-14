package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchEngine;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SearchDocumentTest {

    @Test
    void searchDocumentFactoryMethods() {
        SearchDocument simple = SearchDocument.of("id1", "hello world");
        assertThat(simple.getId()).isEqualTo("id1");
        assertThat(simple.getText()).isEqualTo("hello world");
        assertThat(simple.getFields()).isEmpty();
        assertThat(simple.getVector()).isNull();
        assertThat(simple.getTimestamp()).isZero();
    }

    @Test
    void searchDocumentWithFields() {
        SearchDocument doc = SearchDocument.of("id2", "text", Map.of("name", "tool_a", "desc", "description"));
        assertThat(doc.getFields()).containsEntry("name", "tool_a");
    }

    @Test
    void searchResultComparesByScoreDescending() {
        SearchDocument doc = SearchDocument.of("a", "text");
        SearchResult high = new SearchResult(doc, 0.9);
        SearchResult low = new SearchResult(doc, 0.1);

        assertThat(high.compareTo(low)).isLessThan(0);
    }

    @Test
    void searchEngineDocHelperBuildsTextFromFields() {
        SearchDocument doc = SearchEngine.doc("key", Map.of("name", "tool", "description", "desc text"));
        assertThat(doc.getText()).contains("tool");
        assertThat(doc.getText()).contains("desc text");
        assertThat(doc.getFields()).containsKey("name");
    }
}
