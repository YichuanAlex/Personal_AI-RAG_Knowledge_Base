package com.winning.ihs.agentrt.tools.base;

/**
 * 完整工具定义 — 对应 TS Tool.Info，包含工具元数据和本地化提示词。
 */
public class ToolInfo {
    private String id; // 工具 ID
    private String description; // 工具描述
    private String parameters;     // JSON Schema 参数定义字符串
    private String promptEn;       // 详细英文提示词（来自 TS 基线 .txt）
    private String promptZh;       // 详细中文提示词（英文提示词的翻译）

    public ToolInfo() {}

    public ToolInfo(String id, String description, String parameters) {
        this.id = id;
        this.description = description;
        this.parameters = parameters;
    }

    public ToolInfo(String id, String description, String parameters, String promptEn, String promptZh) {
        this.id = id;
        this.description = description;
        this.parameters = parameters;
        this.promptEn = promptEn;
        this.promptZh = promptZh;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getParameters() { return parameters; }
    public void setParameters(String parameters) { this.parameters = parameters; }
    public String getPromptEn() { return promptEn; }
    public void setPromptEn(String promptEn) { this.promptEn = promptEn; }
    public String getPromptZh() { return promptZh; }
    public void setPromptZh(String promptZh) { this.promptZh = promptZh; }

    /** 根据语言配置返回对应提示词，无提示词时 fallback 到 description */
    public String resolvePrompt(String lang) {
        if ("zh".equals(lang) && promptZh != null && !promptZh.isEmpty()) return promptZh;
        if (promptEn != null && !promptEn.isEmpty()) return promptEn;
        return description;
    }

    public static InfoBuilder builder() { return new InfoBuilder(); }

    public static class InfoBuilder {
        private String id;
        private String description;
        private String parameters;
        private String promptEn;
        private String promptZh;

        public InfoBuilder id(String id) { this.id = id; return this; }
        public InfoBuilder description(String description) { this.description = description; return this; }
        public InfoBuilder parameters(String parameters) { this.parameters = parameters; return this; }
        public InfoBuilder promptEn(String promptEn) { this.promptEn = promptEn; return this; }
        public InfoBuilder promptZh(String promptZh) { this.promptZh = promptZh; return this; }
        public ToolInfo build() { return new ToolInfo(id, description, parameters, promptEn, promptZh); }
    }
}