package com.winning.ihs.agentrt.find.engine;

import java.util.Collections;
import java.util.Map;

/**
 * 通用搜索文档抽象 — 所有可搜索对象的统一视图。
 * <p>
 * 使用方通过适配器模式将具体类型（Memory、McpToolInfo、CliToolEntry、RestToolInfo、SkillInfo 等）
 * 包装为此接口，无需改动原有类。
 */
public interface SearchDocument {

    /** 唯一标识（用于去重） */
    String getId();

    /** 主文本内容（用于全文匹配和 BM25 索引） */
    String getText();

    /** 结构化字段（name、description、schema 等），用于加权字段评分 */
    Map<String, String> getFields();

    /** 可选的向量表示（用于向量相似度搜索），null 表示不支持向量搜索 */
    default float[] getVector() {
        return null;
    }

    /** 可选的时间戳（毫秒，用于时间衰减），0 表示不支持时间衰减 */
    default long getTimestamp() {
        return 0;
    }

    /** 创建简单文档（仅 id + text，无字段无向量） */
    static SearchDocument of(String id, String text) {
        return of(id, text, Collections.emptyMap());
    }

    /** 创建带字段的文档 */
    static SearchDocument of(String id, String text, Map<String, String> fields) {
        return new SimpleSearchDocument(id, text, fields, null, 0);
    }

    /** 创建完整文档 */
    static SearchDocument of(String id, String text, Map<String, String> fields,
                             float[] vector, long timestamp) {
        return new SimpleSearchDocument(id, text, fields, vector, timestamp);
    }
}
