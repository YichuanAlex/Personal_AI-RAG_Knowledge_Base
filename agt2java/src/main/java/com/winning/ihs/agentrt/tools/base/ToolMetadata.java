package com.winning.ihs.agentrt.tools.base;

import java.util.Map;

/** 工具每次调用的元数据 — 对应 TS Tool.Metadata */
public class ToolMetadata {
    private boolean truncated; // 是否被截断
    private String outputPath; // 截断内容的输出文件路径
    private Map<String, Object> extra; // 额外元数据

    public ToolMetadata() {}

    public ToolMetadata(boolean truncated, String outputPath, Map<String, Object> extra) {
        this.truncated = truncated;
        this.outputPath = outputPath;
        this.extra = extra;
    }

    public boolean isTruncated() { return truncated; }
    public void setTruncated(boolean truncated) { this.truncated = truncated; }
    public String getOutputPath() { return outputPath; }
    public void setOutputPath(String outputPath) { this.outputPath = outputPath; }
    public Map<String, Object> getExtra() { return extra; }
    public void setExtra(Map<String, Object> extra) { this.extra = extra; }

    public static MetadataBuilder builder() { return new MetadataBuilder(); }

    public static class MetadataBuilder {
        private boolean truncated;
        private String outputPath;
        private Map<String, Object> extra;

        public MetadataBuilder truncated(boolean truncated) { this.truncated = truncated; return this; }
        public MetadataBuilder outputPath(String outputPath) { this.outputPath = outputPath; return this; }
        public MetadataBuilder extra(Map<String, Object> extra) { this.extra = extra; return this; }
        public ToolMetadata build() { return new ToolMetadata(truncated, outputPath, extra); }
    }
}