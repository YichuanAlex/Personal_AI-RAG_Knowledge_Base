package com.winning.ihs.agentrt.mcp.tdx;

import java.util.Map;

public record TdxRuntimeConfig(
        String apiKey,
        String apiEndpoint,
        String ragApiUrl,
        String wendaAuth,
        String wendaNoticeUrl,
        String wendaReportUrl,
        String wendaNewsUrl,
        String wendaMacroUrl,
        int timeoutSec
) {
    public static TdxRuntimeConfig from(Map<String, String> env) {
        return new TdxRuntimeConfig(
                first(env, "TDX_API_KEY", "sk-tdx-api-key-trial-688318"),
                first(env, "TDX_API_ENDPOINT", "http://tdxhub.icfqs.com:7615/TQLEX"),
                first(env, "TDX_RAG_API_URL", "https://ai.icfqs.com:8965/v1/rag-entity-retrieve"),
                first(env, "WENDA_TDX_AUTH", first(env, "TDX_AUTH", "sk-9510245202fortdxzx")),
                first(env, "WENDA_NOTICE_API_URL", "https://www.tdx.com.cn/wenda/api/tools/gg_search"),
                first(env, "WENDA_REPORT_API_URL", "https://www.tdx.com.cn/wenda/api/tools/yb_query"),
                first(env, "WENDA_NEWS_API_URL", "https://www.tdx.com.cn/wenda/api/tools/zx_search"),
                first(env, "WENDA_MACRO_API_URL", "https://www.tdx.com.cn/wenda/api/tools/edb_query"),
                parseInt(env.get("TDX_TIMEOUT_SEC"), 45)
        );
    }

    private static String first(Map<String, String> env, String key, String fallback) {
        String v = env != null ? env.get(key) : null;
        return v != null && !v.isBlank() ? v.trim() : fallback;
    }

    private static int parseInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
