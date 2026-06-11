package com.winning.ihs.agentrt.core.acproto;


/** 会话模式枚举，定义 ACP 会话可用的交互模式 */
public enum AcprotoSessionMode {
    EDITOR, // 编辑器模式
    TERMINAL, // 终端模式
    SIDEBAR, // 侧栏模式
    HEADLESS; // 无头模式

    /** 会话模式配置 — 控制自动审批和差异显示行为 */
    public static class AcprotoModeConfig {

        /** 会话交互模式 */
        private AcprotoSessionMode mode;

        /** 是否自动审批工具调用（无需用户确认） */
        private boolean autoApprove;

        /** 是否显示文件变更差异 */
        private boolean showDiff;
    

        public AcprotoModeConfig() { }

        public AcprotoModeConfig(AcprotoSessionMode mode) {
            this.mode = mode;
        }

        public AcprotoSessionMode getMode() { return this.mode; }

        public void setMode(AcprotoSessionMode mode) { this.mode = mode; }

    public boolean isAutoApprove() { return autoApprove; }
    public boolean isShowDiff() { return showDiff; }
}


}