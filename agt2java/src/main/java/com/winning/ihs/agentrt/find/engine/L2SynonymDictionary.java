package com.winning.ihs.agentrt.find.engine;

import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.*;

/**
 * 中英同义词词典 — 从 YAML 加载 phrase/token 映射。
 */
public class L2SynonymDictionary {

    private final List<Map.Entry<String, String>> phrasesSorted;
    private final Map<String, List<String>> tokenSynonyms;

    public L2SynonymDictionary(List<Map.Entry<String, String>> phrases, Map<String, List<String>> tokenSynonyms) {
        this.phrasesSorted = phrases != null ? List.copyOf(phrases) : List.of();
        this.tokenSynonyms = tokenSynonyms != null ? Map.copyOf(tokenSynonyms) : Map.of();
    }

    public static L2SynonymDictionary loadClasspath(String resourcePath) {
        InputStream in = L2SynonymDictionary.class.getClassLoader().getResourceAsStream(resourcePath);
        if (in == null) {
            return empty();
        }
        try (in) {
            Yaml yaml = new Yaml();
            @SuppressWarnings("unchecked")
            Map<String, Object> root = yaml.load(in);
            return parse(root);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load synonyms: " + resourcePath, e);
        }
    }

    public static L2SynonymDictionary empty() {
        return new L2SynonymDictionary(List.of(), Map.of());
    }

    @SuppressWarnings("unchecked")
    private static L2SynonymDictionary parse(Map<String, Object> root) {
        if (root == null) return empty();

        List<Map.Entry<String, String>> phrases = new ArrayList<>();
        Object phrasesObj = root.get("phrases");
        if (phrasesObj instanceof Map<?, ?> phraseMap) {
            phraseMap.forEach((k, v) -> {
                if (k != null && v != null) {
                    phrases.add(Map.entry(k.toString().toLowerCase(), v.toString().toLowerCase()));
                }
            });
        }
        phrases.sort((a, b) -> Integer.compare(b.getKey().length(), a.getKey().length()));

        Map<String, List<String>> tokens = new HashMap<>();
        Object tokensObj = root.get("tokens");
        if (tokensObj instanceof Map<?, ?> tokenMap) {
            tokenMap.forEach((k, v) -> {
                if (k == null) return;
                List<String> syns = new ArrayList<>();
                if (v instanceof List<?> list) {
                    for (Object item : list) {
                        if (item != null) syns.add(item.toString().toLowerCase());
                    }
                } else if (v != null) {
                    syns.add(v.toString().toLowerCase());
                }
                if (!syns.isEmpty()) {
                    tokens.put(k.toString().toLowerCase(), List.copyOf(syns));
                }
            });
        }
        return new L2SynonymDictionary(phrases, tokens);
    }

    /** 对 query 应用短语替换，返回附加的英文 token */
    public List<String> expandPhrases(String queryLower) {
        if (queryLower == null || queryLower.isEmpty()) return List.of();
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String remaining = queryLower;
        for (Map.Entry<String, String> entry : phrasesSorted) {
            if (remaining.contains(entry.getKey())) {
                for (String part : entry.getValue().split("\\s+")) {
                    if (!part.isBlank()) out.add(part.trim());
                }
            }
        }
        return new ArrayList<>(out);
    }

    /** 对单个 token 查找同义词 */
    public List<String> expandToken(String token) {
        if (token == null || token.isBlank()) return List.of();
        return tokenSynonyms.getOrDefault(token.toLowerCase(), List.of());
    }

    public List<Map.Entry<String, String>> phrasesSorted() {
        return phrasesSorted;
    }

    public Map<String, List<String>> tokenSynonyms() {
        return tokenSynonyms;
    }
}
