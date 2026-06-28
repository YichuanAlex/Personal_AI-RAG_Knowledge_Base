package com.winning.ihs.agentrt.mcp.tfs;

import java.util.Map;

public record TfsRuntimeConfig(
        String pat,
        String collection,
        String baseUrl,
        boolean debug
) {
    public String serverUrl() {
        String base = baseUrl.replaceAll("/+$", "");
        return base + "/" + collection;
    }

    public TfsRuntimeConfig withCollection(String newCollection) {
        return new TfsRuntimeConfig(pat, newCollection, baseUrl, debug);
    }

    public static TfsRuntimeConfig from(Map<String, String> env) {
        // 集合不在此硬编码兜底：由 mcp.yaml 的 TFS_COLLECTION 提供默认（可选），
        // 或由模型每次调用时按上下文显式传 collection。两者都缺时由 TfsClient 抛错。
        String collection = first(env, "TFS_COLLECTION",
                first(env, "TFS_DEFAULT_COLLECTION", ""));
        String base = first(env, "TFS_URL", "http://tfs2018-web.winning.com.cn:8080/tfs");
        return new TfsRuntimeConfig(
                first(env, "TFS_PAT", ""),
                collection,
                base,
                Boolean.parseBoolean(first(env, "TFS_DEBUG", "false"))
        );
    }

    private static String first(Map<String, String> env, String key, String fallback) {
        String v = env != null ? env.get(key) : null;
        return v != null && !v.isBlank() ? v.trim() : fallback;
    }
}
