package com.winning.ihs.agentrt.rag.api;

/**
 * 文档来源。
 * <p>
 * 支持两种上传方式：(a) content 字符串 — 适用于 MD/TXT/HTML 文本；(b) rawBytes — 适用于 PDF 等二进制格式。
 * 优先使用 rawBytes（非 null 且非空）。
 * </p>
 */
public record DocumentSource(
        String content,                 // 文档原始文本内容（MD/TXT/HTML）
        byte[] rawBytes,                // 文档原始字节（PDF 等二进制格式，优先于 content）
        String title,                   // 文档标题
        String uri,                     // 文档来源 URI
        String format                   // 格式：text/markdown/pdf/html
) {
    /** 无 rawBytes 的便捷构造（文本格式）。 */
    public DocumentSource(String content, String title, String uri, String format) {
        this(content, null, title, uri, format);
    }
}