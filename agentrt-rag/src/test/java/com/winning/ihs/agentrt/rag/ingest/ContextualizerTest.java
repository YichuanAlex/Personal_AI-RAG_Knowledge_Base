package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.Chunk;
import com.winning.ihs.agentrt.rag.spi.ChunkOptions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contextualizer + FixedSizeChunker contextual 联合测试（Phase 2）。
 * Contextualizer 依赖 ChatClient.Builder，单元测试不启动 Spring 容器时 ChatClient 不可用 → 降级。
 */
class ContextualizerTest {

    private final RagProperties props = new RagProperties();
    private final FixedSizeChunker chunker = new FixedSizeChunker();

    @Test
    void contextualizerShouldDegradeWhenChatClientUnavailable() {
        Contextualizer ctx = new Contextualizer(null, props);
        Chunk c1 = new Chunk(0, "糖尿病患者应定期监测血糖。", null, 10, Map.of());
        List<String> prefixes = ctx.contextualize(List.of(c1), "糖尿病管理指南");

        // ChatClient 为 null → 所有前缀为 null（降级，不阻断摄入）
        assertThat(prefixes).hasSize(1);
        assertThat(prefixes.get(0)).isNull();
    }

    @Test
    void chunkWithContextualEnabledShouldCarryPrefixFlag() {
        // 验证 ChunkOptions 传递 contextualEnabled
        ChunkOptions opts = new ChunkOptions(500, 80, true);
        assertThat(opts.contextualEnabled()).isTrue();

        ChunkOptions opts2 = new ChunkOptions(500, 80, false);
        assertThat(opts2.contextualEnabled()).isFalse();
    }

    @Test
    void contextualMaxPrefixTokensConfig() {
        props.getChunk().getContextual().setMaxPrefixTokens(80);
        assertThat(props.getChunk().getContextual().getMaxPrefixTokens()).isEqualTo(80);
    }
}
