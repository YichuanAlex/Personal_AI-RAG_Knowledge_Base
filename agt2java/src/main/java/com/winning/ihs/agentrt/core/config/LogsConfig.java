package com.winning.ihs.agentrt.core.config;

/** 日志配置 — 镜像 TS ConfigInfoLogs */
public class LogsConfig {
    private AppLogConfig app = new AppLogConfig(); // 应用日志配置

    public AppLogConfig getApp() { return app; }

    /** 应用日志配置 — 控制应用主日志文件的存储路径和文件名 */
    public static class AppLogConfig {
        private String dir = ".run/logs"; // 日志文件存储目录
        private String filename = "agentrt.log"; // 日志文件名

        public String getDir() { return dir; }
        public void setDir(String dir) { this.dir = dir; }
        public String getFilename() { return filename; }
        public void setFilename(String filename) { this.filename = filename; }
    }

}