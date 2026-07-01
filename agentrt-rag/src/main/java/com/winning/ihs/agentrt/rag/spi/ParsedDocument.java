package com.winning.ihs.agentrt.rag.spi;

import java.util.Map;

/**
 * 解析后的文档（纯文本 + 文档级 metadata）。
 */
public record ParsedDocument(
        String title,
        String content,
        Map<String, String> metadata,
        String sourceUri
) {}
