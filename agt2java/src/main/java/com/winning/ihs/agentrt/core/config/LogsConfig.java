package com.winning.ihs.agentrt.core.config;

/** 日志配置 — 镜像 TS ConfigInfoLogs */
public class LogsConfig {
    private AppLogConfig app = new AppLogConfig();
    private LlmLogConfig llm = new LlmLogConfig();

    public AppLogConfig getApp() { return app; }
    public LlmLogConfig getLlm() { return llm; }

    /** 应用日志配置 — 控制应用主日志文件的存储路径和文件名 */
    public static class AppLogConfig {
        private String dir = ""; // 兼容字段，目录由全局 rootDir 统一派生
        private String filename = "agentrt.log";

        public String getDir() { return dir; }
        public void setDir(String dir) { this.dir = dir; }
        public String getFilename() { return filename; }
        public void setFilename(String filename) { this.filename = filename; }
    }

    /** LLM HTTP 报文日志配置 — 对应 agentrt.logs.llm.httplog */
    public static class LlmLogConfig {
        private boolean httplog = false;

        public boolean isHttplog() { return httplog; }
        public void setHttplog(boolean httplog) { this.httplog = httplog; }
    }

}