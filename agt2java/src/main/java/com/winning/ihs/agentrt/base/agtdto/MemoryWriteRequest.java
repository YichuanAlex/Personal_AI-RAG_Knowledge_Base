package com.winning.ihs.agentrt.base.agtdto;

/**
 * 记忆写入请求 — 包含目录、路径和内容。
 */
public class MemoryWriteRequest {
    private String directory; // 记忆目录（如 "memory"、"MEMORY"）
    private String path; // 记忆路径
    private String content; // 记忆内容

    public MemoryWriteRequest() { }

    public String getDirectory() { return directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}