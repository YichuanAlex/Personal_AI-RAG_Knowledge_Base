package com.winning.ihs.agentrt.rest.model;

import java.util.List;
import java.util.Map;

/** Catalog v2 — 请求体 schema（Swagger body 参数展开后） */
public record RestRequestBody(
        String name,
        String schemaRef,
        Map<String, Object> properties,
        List<String> required,
        List<String> tenancyFields,
        Map<String, Object> example
) {
    public RestRequestBody {
        properties = properties == null ? Map.of() : Map.copyOf(properties);
        required = required == null ? List.of() : List.copyOf(required);
        tenancyFields = tenancyFields == null ? List.of() : List.copyOf(tenancyFields);
        example = example == null ? Map.of() : Map.copyOf(example);
    }

    public boolean hasProperties() {
        return !properties.isEmpty();
    }
}
