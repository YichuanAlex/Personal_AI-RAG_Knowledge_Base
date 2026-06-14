package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.L1Tokenizer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Query 扩展器 — 在分词基础上追加中英同义词 token，解决跨语言检索 miss。
 * <p>
 * 压测报告结论：chinese_mixed / synonym 分桶 Hit@1=0 的主因是 query 中文、文档英文，
 * 无字符重叠。扩展后 token 可命中英文字段。
 */
public class L2QueryExpander {

    private final L2SynonymDictionary dictionary;

    public L2QueryExpander(L2SynonymDictionary dictionary) {
        this.dictionary = dictionary != null ? dictionary : L2SynonymDictionary.empty();
    }

    public static L2QueryExpander defaults() {
        return FinderLexicon.REST.expander();
    }

    public static L2QueryExpander forRest() {
        return FinderLexicon.REST.expander();
    }

    public static L2QueryExpander forMcp() {
        return FinderLexicon.MCP.expander();
    }

    public static L2QueryExpander forTool() {
        return FinderLexicon.TOOL.expander();
    }

    public static L2QueryExpander forSkill() {
        return FinderLexicon.SKILL.expander();
    }

    /**
     * 扩展 query：原始分词 + 短语映射 + token 同义词，去重保序。
     */
    public List<String> expand(String query, List<String> baseTokens) {
        LinkedHashSet<String> expanded = new LinkedHashSet<>();
        if (baseTokens != null) {
            expanded.addAll(baseTokens);
        }

        String queryLower = query != null ? query.toLowerCase().trim() : "";
        if (!queryLower.isEmpty()) {
            List<String> safeTokens = baseTokens != null ? baseTokens : List.<String>of();
            List<String> phraseTokens = dictionary.expandPhrases(queryLower);
            expanded.addAll(phraseTokens);
            for (String token : safeTokens) {
                expanded.addAll(dictionary.expandToken(token));
            }
            // 对短语扩展结果再拆词（捕获 multi-word 英文扩展）
            for (String phraseToken : phraseTokens) {
                for (String part : phraseToken.split("\\s+")) {
                    if (!part.isBlank()) expanded.add(part.trim());
                }
            }
        }

        return new ArrayList<>(expanded);
    }

    /** 分词 + 扩展一步完成 */
    public List<String> tokenizeAndExpand(String query, L1Tokenizer tokenizer) {
        List<String> base = tokenizer != null ? tokenizer.tokenize(query) : List.of();
        return expand(query, base);
    }
}
