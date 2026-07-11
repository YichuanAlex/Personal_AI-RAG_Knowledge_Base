package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.util.List;

/**
 * 语义黄金断言文件加载器（T6）。每个 demo 主题一份 JSON：
 *
 * <pre>
 * {
 *   "docId": "ui-eaf5bc0e",
 *   "theme": "PSC",
 *   "title": "...",
 *   "boundaries": "ALIGNED_WITH_PARSER; NOT_RETRIEVAL; NOT_E2E",
 *   "fixtures": ["/fixtures/psc/page_1.json", ...],
 *   "assertions": [ { SemanticAssertion json }, ... ]
 * }
 * </pre>
 */
public record ParserSemanticGolden(
        String docId,
        String theme,
        String title,
        String boundaries,
        List<String> fixtures,
        List<SemanticAssertion> assertions
) {

    private static final ObjectMapper M = new ObjectMapper();

    public static ParserSemanticGolden load(String resourcePath) throws Exception {
        try (InputStream in = ParserSemanticGolden.class.getResourceAsStream(resourcePath)) {
            if (in == null) throw new IllegalArgumentException("missing golden file: " + resourcePath);
            JsonNode root = M.readTree(in);
            String docId = root.path("docId").asText();
            String theme = root.path("theme").asText();
            String title = root.path("title").asText();
            String boundaries = root.path("boundaries").asText();
            List<String> fixtures = M.convertValue(root.path("fixtures"), List.class);
            List<SemanticAssertion> assertions = new java.util.ArrayList<>();
            for (JsonNode a : root.path("assertions")) {
                assertions.add(SemanticAssertion.fromJson(a));
            }
            return new ParserSemanticGolden(docId, theme, title, boundaries, fixtures, assertions);
        }
    }
}
