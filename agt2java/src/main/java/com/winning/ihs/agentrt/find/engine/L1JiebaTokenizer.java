package com.winning.ihs.agentrt.find.engine;

import com.huaban.analysis.jieba.JiebaSegmenter;
import com.huaban.analysis.jieba.JiebaSegmenter.SegMode;
import com.huaban.analysis.jieba.SegToken;

import java.util.ArrayList;
import java.util.List;

/**
 * 结巴分词器 — 基于 jieba-analysis，默认使用 {@link SegMode#SEARCH} 模式，
 * 适合搜索引擎场景的 query / 文档分词。
 * <p>
 * 英文 snake_case、路径分隔符等仍建议与 {@link L1SimpleTokenizer} 组合使用。
 */
public class L1JiebaTokenizer implements L1Tokenizer {

    private static final JiebaSegmenter SEGMENTER = new JiebaSegmenter();

    private final SegMode mode;
    private final boolean toLowerCase;

    public L1JiebaTokenizer() {
        this(SegMode.SEARCH, true);
    }

    public L1JiebaTokenizer(SegMode mode, boolean toLowerCase) {
        this.mode = mode;
        this.toLowerCase = toLowerCase;
    }

    @Override
    public List<String> tokenize(String text) {
        if (text == null || text.isEmpty()) {
            return List.of();
        }
        String input = toLowerCase ? text.toLowerCase() : text;
        List<SegToken> segments = SEGMENTER.process(input, mode);
        List<String> tokens = new ArrayList<>(segments.size());
        for (SegToken seg : segments) {
            String trimmed = seg.word.trim();
            if (!trimmed.isEmpty()) {
                tokens.add(trimmed);
            }
        }
        return tokens;
    }
}
