package com.winning.ihs.agentrt.core.webpty;

import java.util.Map;

/**
 * WebPTY Schema 定义 — 对应 TS webpty/WebPtySchemas.ts 1:1。
 *
 * TS WebPtySchemas 定义 PTY 数据结构。
 *
 * Java 版：结构 1:1 对齐。
 */
public class WebPtySchemas {

    /** PTY 创建请求 — 定义创建终端会话所需参数 */
    public static class PtyCreateRequest {
        private String sessionID;               // 所属会话 ID
        private String shell = "/bin/bash";     // Shell 类型，默认 bash
        private int cols = 80;                  // 终端列数，默认 80
        private int rows = 24;                  // 终端行数，默认 24
        private Map<String, String> env = Map.of(); // 环境变量映射

        public PtyCreateRequest() { }

        public PtyCreateRequest(String sessionID) {
            this.sessionID = sessionID;
        }

        public String getSessionID() { return this.sessionID; }
        public void setSessionID(String sessionID) { this.sessionID = sessionID; }
        public String getShell() { return shell; }
        public void setShell(String shell) { this.shell = shell; }
        public int getCols() { return cols; }
        public void setCols(int cols) { this.cols = cols; }
        public int getRows() { return rows; }
        public void setRows(int rows) { this.rows = rows; }
        public Map<String, String> getEnv() { return env; }
        public void setEnv(Map<String, String> env) { this.env = env; }
    }

    /** PTY 调整大小请求 — 定义终端尺寸变更参数 */
    public static class PtyResizeRequest {
        private String sessionID;               // 所属会话 ID
        private int cols;                       // 新列数
        private int rows;                       // 新行数

        public PtyResizeRequest() { }

        public PtyResizeRequest(String sessionID) {
            this.sessionID = sessionID;
        }

        public String getSessionID() { return this.sessionID; }
        public void setSessionID(String sessionID) { this.sessionID = sessionID; }
        public int getCols() { return cols; }
        public void setCols(int cols) { this.cols = cols; }
        public int getRows() { return rows; }
        public void setRows(int rows) { this.rows = rows; }
    }

    /** PTY 写入请求 — 定义向终端发送输入数据的参数 */
    public static class PtyWriteRequest {
        private String sessionID;               // 所属会话 ID
        private String input;                   // 输入内容

        public PtyWriteRequest() { }

        public PtyWriteRequest(String sessionID) {
            this.sessionID = sessionID;
        }

        public String getSessionID() { return this.sessionID; }
        public void setSessionID(String sessionID) { this.sessionID = sessionID; }
        public String getInput() { return input; }
        public void setInput(String input) { this.input = input; }
    }

    /** PTY 终止请求 — 定义终止终端会话的参数 */
    public static class PtyKillRequest {
        private String sessionID;               // 所属会话 ID

        public PtyKillRequest() { }

        public PtyKillRequest(String sessionID) {
            this.sessionID = sessionID;
        }

        public String getSessionID() { return this.sessionID; }
        public void setSessionID(String sessionID) { this.sessionID = sessionID; }
    }

    /** PTY 会话信息 — 描述终端会话的当前状态 */
    public static class PtyInfo {
        private String sessionID;               // 所属会话 ID
        private String shell;                   // Shell 类型
        private int cols;                       // 终端列数
        private int rows;                       // 终端行数
        private boolean active;                 // 会话是否活跃

        public PtyInfo() { }

        public PtyInfo(String sessionID) {
            this.sessionID = sessionID;
        }

        public String getSessionID() { return this.sessionID; }
        public void setSessionID(String sessionID) { this.sessionID = sessionID; }
        public String getShell() { return shell; }
        public void setShell(String shell) { this.shell = shell; }
        public int getCols() { return cols; }
        public void setCols(int cols) { this.cols = cols; }
        public int getRows() { return rows; }
        public void setRows(int rows) { this.rows = rows; }
        public boolean isActive() { return active; }
        public void setActive(boolean active) { this.active = active; }
    }
}