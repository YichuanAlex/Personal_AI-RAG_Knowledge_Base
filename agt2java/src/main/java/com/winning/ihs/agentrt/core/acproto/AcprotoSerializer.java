package com.winning.ihs.agentrt.core.acproto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;

/**
 * Serialization helper for ACP — mirrors TS agent/acproto/AcprotoSerializer.ts 1:1.
 */
public class AcprotoSerializer {
    private static final Logger log = LoggerFactory.getLogger(AcprotoSerializer.class);

    private static final ObjectMapper MAPPER = new ObjectMapper(); // JSON 序列化/反序列化器

    /** 将对象序列化为 JSON 字符串 */
    public String serialize(Object obj) {
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (Exception e) {
            log.warn("ACP serialize failed: {}", e.getMessage());
            return "{}";
        }
    }

    /** 将 JSON 字符串反序列化为指定类型的对象 */
    public <T> T deserialize(String str, Class<T> clazz) {
        try {
            return MAPPER.readValue(str, clazz);
        } catch (Exception e) {
            log.warn("ACP deserialize failed: {}", e.getMessage());
            return null;
        }
    }
}
