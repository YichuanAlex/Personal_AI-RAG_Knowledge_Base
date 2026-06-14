package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.L2QueryExpander;
import com.winning.ihs.agentrt.find.engine.L1CompositeTokenizer;
import com.winning.ihs.agentrt.find.engine.L1Tokenizer;

/**
 * Search 管道工厂 — 创建 L1–L7 生产最优 SearchEngine（P-OPT），委托给 SearchEngine.Builder。
 * @deprecated 使用 {@link SearchEngine#builder()} 直接构建。
 */
@Deprecated
public final class SearchPipelineFactory {

    private SearchPipelineFactory() {}

    @Deprecated
    public static SearchEngine optimal() {
        return optimal(L1CompositeTokenizer.defaultTokenizer());
    }

    @Deprecated
    public static SearchEngine optimal(L1Tokenizer tokenizer) {
        return SearchEngine.builder()
                .tokenizer(tokenizer)
                .queryExpander(L2QueryExpander.defaults())
                .build();
    }
}