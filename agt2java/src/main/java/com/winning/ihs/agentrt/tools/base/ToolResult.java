package com.winning.ihs.agentrt.tools.base;

/** 工具执行结果 — 对应 TS Tool.Result */
public class ToolResult {
    private String title; // 结果标题
    private String output; // 输出内容
    private ToolMetadata metadata; // 元数据

    public ToolResult() {}

    public ToolResult(String title, String output, ToolMetadata metadata) {
        this.title = title;
        this.output = output;
        this.metadata = metadata;
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getOutput() { return output; }
    public void setOutput(String output) { this.output = output; }
    public ToolMetadata getMetadata() { return metadata; }
    public void setMetadata(ToolMetadata metadata) { this.metadata = metadata; }

    public static ResultBuilder builder() { return new ResultBuilder(); }

    public static class ResultBuilder {
        private String title;
        private String output;
        private ToolMetadata metadata;

        public ResultBuilder title(String title) { this.title = title; return this; }
        public ResultBuilder output(String output) { this.output = output; return this; }
        public ResultBuilder metadata(ToolMetadata metadata) { this.metadata = metadata; return this; }
        public ToolResult build() { return new ToolResult(title, output, metadata); }
    }
}