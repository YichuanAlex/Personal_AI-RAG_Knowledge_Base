package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

/**
 * Parser 语义单元测试的通用断言 schema（T6 泛化）。
 *
 * <p>把 PscRealArtifactChunkIntegrityTest 中散落的硬断言抽成可声明、可加载、可失败的数据驱动断言。
 * 全部 8 类断言只对齐 Parser 产物（DocumentBlock / ParsedArtifact），不触碰检索、不触碰 E2E。
 *
 * <p>schema 字段：
 * <pre>
 * {
 *   "id": "psc-3-t1-present",          // 唯一断言 id
 *   "type": "TEXT_PRESENT",            // 8 类之一
 *   "description": "human readable",
 *   "severity": "MUST",                // MUST | SHOULD（SHOULD 不阻断门禁）
 *   "page": 3,                         // 可选：限定到某页（1-based）
 *   "params": { ... }                  // 类型相关参数，见 SCHEMA.md
 * }
 * </pre>
 */
public record SemanticAssertion(
        String id,
        Type type,
        String description,
        Severity severity,
        Integer page,
        Map<String, Object> params
) {

    public enum Type {
        TEXT_PRESENT,
        TEXT_ABSENT,
        READING_ORDER,
        TABLE_CELL_RELATION,
        HEADING_HIERARCHY,
        BOILERPLATE_ABSENT,
        FORMULA_PRESENCE,
        SOURCE_GROUNDING
    }

    public enum Severity { MUST, SHOULD }

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static SemanticAssertion fromJson(JsonNode node) {
        Type type = Type.valueOf(node.path("type").asText().toUpperCase());
        Severity sev = node.has("severity")
                ? Severity.valueOf(node.path("severity").asText().toUpperCase()) : Severity.MUST;
        Integer page = node.has("page") && !node.path("page").isNull()
                ? node.path("page").asInt() : null;
        Map<String, Object> params = node.has("params") && !node.path("params").isNull()
                ? MAPPER.convertValue(node.path("params"), Map.class) : Map.of();
        return new SemanticAssertion(
                node.path("id").asText(),
                type,
                node.path("description").asText(),
                sev,
                page,
                params);
    }

    public boolean isMust() {
        return severity != Severity.SHOULD;
    }

    public String str(String key) {
        Object v = params.get(key);
        return v == null ? null : String.valueOf(v);
    }

    public boolean bool(String key, boolean dflt) {
        Object v = params.get(key);
        return v == null ? dflt : Boolean.parseBoolean(String.valueOf(v));
    }

    public int intOr(String key, int dflt) {
        Object v = params.get(key);
        if (v == null) return dflt;
        return v instanceof Number n ? n.intValue() : Integer.parseInt(String.valueOf(v));
    }

    public double dblOr(String key, double dflt) {
        Object v = params.get(key);
        if (v == null) return dflt;
        return v instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(v));
    }

    @SuppressWarnings("unchecked")
    public List<String> list(String key) {
        Object v = params.get(key);
        if (v == null) return List.of();
        if (v instanceof List<?> l) return l.stream().map(e -> String.valueOf(e)).toList();
        return List.of(String.valueOf(v));
    }
}
