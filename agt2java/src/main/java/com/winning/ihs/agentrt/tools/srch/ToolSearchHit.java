package com.winning.ihs.agentrt.tools.srch;

import java.util.LinkedHashMap;
import java.util.Map;

/** 统一 tool_search 命中条目 */
public record ToolSearchHit(
        ToolFamily family,
        String toolKey,
        double score,
        String title,
        String description,
        Map<String, String> meta) {

    public String invokeTool() {
        return family.invokeTool();
    }

    public String helpTool() {
        return family.helpTool();
    }

    public static Map<String, String> metaOf(String... kv) {
        Map<String, String> meta = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i] != null && kv[i + 1] != null) {
                meta.put(kv[i], kv[i + 1]);
            }
        }
        return meta;
    }
}
