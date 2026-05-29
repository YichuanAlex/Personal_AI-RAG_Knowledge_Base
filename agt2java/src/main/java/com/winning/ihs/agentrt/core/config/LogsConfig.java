package com.winning.ihs.agentrt.core.config;

/** 日志配置 — 镜像 TS ConfigInfoLogs */
public class LogsConfig {
    private AppLogConfig app = new AppLogConfig();
    private LlmLogConfig llm = new LlmLogConfig();

    public AppLogConfig getApp() { return app; }
    public LlmLogConfig getLlm() { return llm; }

    /** 应用日志配置 — 控制应用主日志文件的存储路径和文件名 */
    public static class AppLogConfig {
        private String dir = ""; // 空字符串表示从 deployment.rootDir 派生
        private String filename = "agentrt.log";

        public String getDir() { return dir; }
        public void setDir(String dir) { this.dir = dir; }
        public String getFilename() { return filename; }
        public void setFilename(String filename) { this.filename = filename; }
    }

    /** LLM 调用日志配置 — 控制大模型请求的日志观察开关 */
    public static class LlmLogConfig {
        private boolean chatModel = false;
        private boolean http = false;

        public boolean isChatModel() { return chatModel; }
        public void setChatModel(boolean chatModel) { this.chatModel = chatModel; }
        public boolean isHttp() { return http; }
        public void setHttp(boolean http) { this.http = http; }
    }

}