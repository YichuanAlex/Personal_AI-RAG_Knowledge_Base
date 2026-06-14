package com.winning.ihs.agentrt.find.engine;

import java.util.List;

/**
 * 分词器接口 — 将查询文本拆分为 token 列表。
 * <p>
 * 不同实现可组合使用（通过 {@link L1CompositeTokenizer}）。
 */
public interface L1Tokenizer {

    /**
     * 对输入文本进行分词。
     *
     * @param text 输入文本（不为 null）
     * @return token 列表（不为 null，可能为空）
     */
    List<String> tokenize(String text);
}
