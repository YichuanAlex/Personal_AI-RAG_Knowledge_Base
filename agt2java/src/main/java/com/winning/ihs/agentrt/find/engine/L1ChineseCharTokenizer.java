package com.winning.ihs.agentrt.find.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * 中文字级分词器 — 检测文本中的中文字符，将每个汉字拆为独立 token。
 * <p>
 * 用于补充 {@link L1SimpleTokenizer} 对中文的处理不足。
 * 对应原 McpSearchTool 和 RestSearchIndex 中的中文字级拆分逻辑。
 */
public class L1ChineseCharTokenizer implements L1Tokenizer {

    /** Unicode CJK 统一汉字基本区范围 */
    private static final int CJK_START = 0x4e00;
    private static final int CJK_END = 0x9fff;

    private final boolean toLowerCase;

    public L1ChineseCharTokenizer() {
        this(true);
    }

    public L1ChineseCharTokenizer(boolean toLowerCase) {
        this.toLowerCase = toLowerCase;
    }

    @Override
    public List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return tokens;
        }
        String input = toLowerCase ? text.toLowerCase() : text;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (isChinese(c)) {
                tokens.add(String.valueOf(c));
            }
        }
        return tokens;
    }

    /** 判断字符是否为 CJK 统一汉字 */
    public static boolean isChinese(char c) {
        return c >= CJK_START && c <= CJK_END;
    }

    /** 判断文本是否包含中文字符 */
    public static boolean containsChinese(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            if (isChinese(text.charAt(i))) return true;
        }
        return false;
    }
}
