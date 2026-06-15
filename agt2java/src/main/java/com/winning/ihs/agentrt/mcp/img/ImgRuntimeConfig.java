package com.winning.ihs.agentrt.mcp.img;

import java.util.Map;

public record ImgRuntimeConfig(
        String apiKey,
        String baseUrl,
        String model,
        String imageDetail,
        String contentOrder,
        boolean debug,
        String imageMode
) {
    public static ImgRuntimeConfig from(Map<String, String> env) {
        return new ImgRuntimeConfig(
                first(env, "IMG_MCP_API_KEY", ""),
                normalizeBase(first(env, "IMG_MCP_BASE_URL", "http://localhost:1235")),
                first(env, "IMG_MCP_MODEL", "qwen/qwen3.6-35b-a3b"),
                first(env, "IMG_MCP_IMAGE_DETAIL", "auto"),
                first(env, "IMG_MCP_CONTENT_ORDER", "text-first"),
                Boolean.parseBoolean(first(env, "IMG_MCP_DEBUG", "false")),
                first(env, "IMG_MCP_IMAGE_MODE", "base64")
        );
    }

    public boolean isImageFirst() {
        return "image-first".equalsIgnoreCase(contentOrder);
    }

    public boolean isFilepathMode() {
        return "filepath".equalsIgnoreCase(imageMode);
    }

    private static String first(Map<String, String> env, String key, String fallback) {
        String v = env != null ? env.get(key) : null;
        return v != null && !v.isBlank() ? v.trim() : fallback;
    }

    private static String normalizeBase(String base) {
        String trimmed = base.replaceAll("/+$", "");
        return trimmed.endsWith("/v1") ? trimmed : trimmed + "/v1";
    }
}
