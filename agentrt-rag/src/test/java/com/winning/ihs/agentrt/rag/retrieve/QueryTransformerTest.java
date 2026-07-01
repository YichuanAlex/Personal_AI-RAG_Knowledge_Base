package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * QueryTransformer 测试（Phase 2）。
 * ChatClient 不可用时降级为原 query 不变。
 */
class QueryTransformerTest {

    private final RagProperties props = new RagProperties();

    @Test
    void shouldDegradeWhenChatClientUnavailable() {
        QueryTransformer qt = new QueryTransformer(null, props);
        String result = qt.transform("糖尿病用什么药");
        // ChatClient 为 null → 返回原 query
        assertThat(result).isEqualTo("糖尿病用什么药");
    }

    @Test
    void shouldReturnOriginalWhenQueryEmpty() {
        QueryTransformer qt = new QueryTransformer(null, props);
        assertThat(qt.transform("")).isEmpty();
        assertThat(qt.transform(null)).isNull();
    }

    @Test
    void configDefaultsShouldBeDisabled() {
        assertThat(props.getSearch().getQueryTransform().isEnabled()).isFalse();
        assertThat(props.getSearch().getQueryTransform().getMaxExpandedKeywords()).isEqualTo(3);
    }
}
