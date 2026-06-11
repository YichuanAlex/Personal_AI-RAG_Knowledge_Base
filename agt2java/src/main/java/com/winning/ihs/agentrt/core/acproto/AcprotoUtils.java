package com.winning.ihs.agentrt.core.acproto;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Utility methods for ACP — mirrors TS agent/acproto/AcprotoUtils.ts.
 * Provides helpers for session ID generation, capability parsing, and response formatting.
 */
public class AcprotoUtils {

    /** 生成唯一的会话ID
     * @return 新的会话ID字符串 */
    public static String generateSessionId() {
        return "acp_" + UUID.randomUUID().toString().replace("-", "");
    }

    /** 解析能力字符串为结构化映射
     * 能力字符串格式："name:value1,value2" 或仅 "name"
     * @param cap 要解析的能力字符串
     * @return 包含 "name" 和可选 "params" 键的映射 */
    public static Map<String, Object> parseCapability(String cap) {
        Map<String, Object> result = new HashMap<>();
        if (cap == null || cap.isEmpty()) {
            return result;
        }
        if (cap.contains(":")) {
            String name = cap.substring(0, cap.indexOf(':'));
            String paramsStr = cap.substring(cap.indexOf(':') + 1);
            result.put("name", name);
            result.put("params", paramsStr.split(","));
        } else {
            result.put("name", cap);
        }
        return result;
    }

    /** 格式化响应对象为字符串用于 ACP 传输
     * @param result 要格式化的结果对象
     * @return 格式化后的字符串表示 */
    public static String formatResponse(Object result) {
        if (result == null) {
            return "";
        }
        return result.toString();
    }
}