package com.winning.ihs.agentic.modules.knowledge.dto;

import lombok.Data;

@Data
public class KnowledgeUploadRequest {
    private String directory;
    private String title;
    private String content;
    private byte[] rawBytes;            // 二进制内容（PDF 等，Base64 传输）
    private String format;              // 格式：markdown/text/pdf/html
    private String collection;
}
