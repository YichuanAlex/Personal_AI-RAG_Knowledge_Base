package com.winning.ihs.agentrt.find.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * 简单分词器 — 按空格、标点、常见分隔符拆分，转小写。
 * <p>
 * 对应原 McpSearchTool / CliToolSearchTool / RestSearchIndex 中的基础拆分逻辑。
 */
public class L1SimpleTokenizer implements L1Tokenizer {

    /** 默认分隔符正则：空格、逗号、分号、中文标点、斜杠、反斜杠、连字符、下划线 */
    private static final String DEFAULT_DELIMITERS = "[\\s,;，；。、/\\\\\\-_]+";

    private final String delimiters;
    private final boolean toLowerCase;

    public L1SimpleTokenizer() {
        this(DEFAULT_DELIMITERS, true);
    }

    public L1SimpleTokenizer(String delimiters, boolean toLowerCase) {
        this.delimiters = delimiters;
        this.toLowerCase = toLowerCase;
    }

    @Override
    public List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return tokens;
        }
        String input = toLowerCase ? text.toLowerCase() : text;
        String[] parts = input.split(delimiters);
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty()) {
                tokens.add(trimmed);
            }
        }
        return tokens;
    }
}
