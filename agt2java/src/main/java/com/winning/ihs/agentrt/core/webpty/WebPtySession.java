package com.winning.ihs.agentrt.core.webpty;

/**
 * WebPTY 会话数据类 — 对应 TS webpty/WebPtySession.ts 1:1。
 * 描述单个 PTY 终端会话的元数据和状态。
 */
public class WebPtySession {
    private String sessionID;                  // 会话唯一标识
    private String shell;                      // Shell 类型
    private int cols = 80;                     // 终端列数，默认 80
    private int rows = 24;                     // 终端行数，默认 24
    private long createdAt;                    // 创建时间戳
    private boolean active = true;             // 会话是否活跃

    public WebPtySession() { }

    public String getSessionID() { return sessionID; }
    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
    public String getShell() { return shell; }
    public void setShell(String shell) { this.shell = shell; }
    public int getCols() { return cols; }
    public void setCols(int cols) { this.cols = cols; }
    public int getRows() { return rows; }
    public void setRows(int rows) { this.rows = rows; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}