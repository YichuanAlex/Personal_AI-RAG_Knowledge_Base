package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.L2QueryExpander;
import com.winning.ihs.agentrt.find.engine.L1CompositeTokenizer;
import com.winning.ihs.agentrt.find.engine.L1Tokenizer;

/**
 * Search 管道工厂 — 组装 L1–L5 生产默认管道（P-OPT）。
 */
public final class SearchPipelineFactory {

    private SearchPipelineFactory() {}

    /** 生产 P-OPT：L1 Jieba + L2 Expand + L3 Union + fallback */
    public static SearchPipeline optimal() {
        return optimal(L1CompositeTokenizer.defaultTokenizer());
    }

    public static SearchPipeline optimal(L1Tokenizer tokenizer) {
        return SearchPipeline.optimalDefaults()
                .tokenizer(tokenizer)
                .queryExpander(L2QueryExpander.defaults())
                .build();
    }
}
