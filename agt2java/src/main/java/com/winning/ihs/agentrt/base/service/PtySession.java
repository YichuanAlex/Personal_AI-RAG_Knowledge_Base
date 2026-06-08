package com.winning.ihs.agentrt.base.service;

/**
    * PTY 会话数据类 — 表示一个伪终端进程实例
 */
public class PtySession {
    public String id; // session ID
    public Process process; // PTY 进程对象
    public String shell; // shell 路径（如 /bin/bash）
    public String cwd; // 工作目录
    public String status; // 运行状态："running"、"exited"、"closed"
    public int exitCode; // 进程退出码
    public long createdAt; // 创建时间戳

    public PtySession() { }

    public PtySession(String id) {
        this.id = id;
    }

    public String getId() { return this.id; }

    public void setId(String id) { this.id = id; }
}