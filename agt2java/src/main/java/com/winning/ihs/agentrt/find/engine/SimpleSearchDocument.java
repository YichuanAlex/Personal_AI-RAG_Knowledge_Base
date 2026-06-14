package com.winning.ihs.agentrt.find.engine;

import java.util.Collections;
import java.util.Map;

/**
 * SearchDocument 的简单实现 — 不可变数据载体。
 */
class SimpleSearchDocument implements SearchDocument {

    private final String id;
    private final String text;
    private final Map<String, String> fields;
    private final float[] vector;
    private final long timestamp;

    SimpleSearchDocument(String id, String text, Map<String, String> fields,
                         float[] vector, long timestamp) {
        this.id = id;
        this.text = text != null ? text : "";
        this.fields = fields != null ? Collections.unmodifiableMap(fields) : Collections.emptyMap();
        this.vector = vector;
        this.timestamp = timestamp;
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public String getText() {
        return text;
    }

    @Override
    public Map<String, String> getFields() {
        return fields;
    }

    @Override
    public float[] getVector() {
        return vector;
    }

    @Override
    public long getTimestamp() {
        return timestamp;
    }

    @Override
    public String toString() {
        return "SimpleSearchDocument{id='" + id + "', text='" +
               (text.length() > 50 ? text.substring(0, 50) + "..." : text) + "'}";
    }
}
