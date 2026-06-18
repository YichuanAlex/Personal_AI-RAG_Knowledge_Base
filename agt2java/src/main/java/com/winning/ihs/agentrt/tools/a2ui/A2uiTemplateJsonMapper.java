package com.winning.ihs.agentrt.tools.a2ui;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * A2UI 模板接口专用 JSON 序列化器。
 *
 * <p>宿主应用（如 mcpserver-mdt）可能启用 {@code WRITE_NUMBERS_AS_STRINGS} 全局配置；
 * 模板 JSON 需原样保留数字/布尔类型，故本接口预序列化为字符串响应，不经过宿主 {@code @Primary ObjectMapper}。
 */
public final class A2uiTemplateJsonMapper {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private A2uiTemplateJsonMapper() {}

    public static ObjectNode createObjectNode() {
        return MAPPER.createObjectNode();
    }

    public static String writeValueAsString(ObjectNode body) throws JsonProcessingException {
        return MAPPER.writeValueAsString(body);
    }
}
