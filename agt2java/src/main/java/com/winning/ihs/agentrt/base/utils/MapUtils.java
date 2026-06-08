package com.winning.ihs.agentrt.base.utils;

import java.util.HashMap;
import java.util.Map;

/**
    * Map 工具类 — 提供深度合并等通用操作
    * 原 TS 版 remeda mergeDeep 的 Java 实现
 */
public final class MapUtils {

    private MapUtils() {} // 禁止实例化

    /**
        * 深度合并两个 Map — 嵌套 Map 递归合并，普通值后者覆盖前者
        * @param base    基础 Map
        * @param overlay 覆盖 Map（优先级更高）
        * @return 合并后的新 Map（不修改原始 Map）
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> deepMerge(Map<String, Object> base, Map<String, Object> overlay) {
        if (base == null) return overlay != null ? new HashMap<>(overlay) : new HashMap<>();
        if (overlay == null) return new HashMap<>(base);

        Map<String, Object> result = new HashMap<>(base);
        for (Map.Entry<String, Object> entry : overlay.entrySet()) {
            String key = entry.getKey();
            Object overlayVal = entry.getValue();

            if (result.containsKey(key)) {
                Object baseVal = result.get(key);
                if (baseVal instanceof Map && overlayVal instanceof Map) {
                    result.put(key, deepMerge((Map<String, Object>) baseVal, (Map<String, Object>) overlayVal));
                } else {
                    result.put(key, overlayVal);
                }
            } else {
                result.put(key, overlayVal);
            }
        }
        return result;
    }
}