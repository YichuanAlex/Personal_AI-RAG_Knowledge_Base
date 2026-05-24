package com.winning.ihs.agentrt.core.config;

/**
 * UI 配置 — 控制 AgentRT 前端展示行为。
 * 镜像 TS ConfigInfoUI。
 */
public class UiConfig {
    private TimelineConfig timeline = new TimelineConfig(); // 时间线展示配置

    public TimelineConfig getTimeline() { return timeline; }

    /** 时间线展示配置 — 控制对话时间线中推理摘要和工具展开的显示方式 */
    public static class TimelineConfig {
        private boolean showReasoningSummary = true; // 是否显示推理过程摘要
        private boolean expandShellTools = false; // 是否默认展开 Shell 工具输出
        private boolean expandEditTools = false; // 是否默认展开编辑工具输出
        private String reasoningDisplay = "auto-collapse"; // 推理过程展示模式

        public boolean isShowReasoningSummary() { return showReasoningSummary; }
        public void setShowReasoningSummary(boolean showReasoningSummary) { this.showReasoningSummary = showReasoningSummary; }
        public boolean isExpandShellTools() { return expandShellTools; }
        public void setExpandShellTools(boolean expandShellTools) { this.expandShellTools = expandShellTools; }
        public boolean isExpandEditTools() { return expandEditTools; }
        public void setExpandEditTools(boolean expandEditTools) { this.expandEditTools = expandEditTools; }
        public String getReasoningDisplay() { return reasoningDisplay; }
        public void setReasoningDisplay(String reasoningDisplay) { this.reasoningDisplay = reasoningDisplay; }
    }
}