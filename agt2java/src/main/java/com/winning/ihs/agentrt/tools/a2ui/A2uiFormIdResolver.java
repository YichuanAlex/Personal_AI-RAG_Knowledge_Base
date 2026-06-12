package com.winning.ihs.agentrt.tools.a2ui;

/**
 * 将工具参数 / HTTP 查询中的 formId、surfaceId 规范为目录内可查找的标识。
 */
public final class A2uiFormIdResolver {

    private A2uiFormIdResolver() {
    }

    public static boolean isPlaceholderFormId(String formId) {
        if (formId == null || formId.isBlank()) {
            return true;
        }
        String id = formId.trim().toLowerCase();
        return "a2ui".equals(id)
                || "a2ui-form".equals(id)
                || "unknown".equals(id)
                || "null".equals(id);
    }

    /** 工具入参：优先 formId，占位符时退回 surfaceId。 */
    public static String pickToolFormId(String formId, String surfaceId) {
        if (!isPlaceholderFormId(formId)) {
            return formId.trim();
        }
        if (surfaceId != null && !surfaceId.isBlank()) {
            return surfaceId.trim();
        }
        return formId != null && !formId.isBlank() ? formId.trim() : "unknown";
    }

    /**
     * 结合目录元数据，将 surfaceId / 文件名 / 中文 formId 统一为模板 formId。
     */
    public static String canonicalFormId(String formIdOrSurfaceId) {
        if (formIdOrSurfaceId == null || formIdOrSurfaceId.isBlank()) {
            return formIdOrSurfaceId;
        }
        String raw = formIdOrSurfaceId.trim();
        if (isPlaceholderFormId(raw)) {
            return raw;
        }
        A2uiCatalogResolver.FormMeta meta = A2uiCatalogResolver.resolve(raw);
        return meta != null && meta.formId != null && !meta.formId.isBlank() ? meta.formId : raw;
    }
}
