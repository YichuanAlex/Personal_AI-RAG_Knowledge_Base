package com.winning.ihs.agentrt.rag.spi;

import java.util.List;
import java.util.Map;

/**
 * 统一结构化内容块 — 借鉴 Ragent sealed Block + Docling DocItemLabel + RAG-Anything content_list。
 *
 * <p>第一阶段使用单 record + type 字段，第二阶段可拆 sealed hierarchy。</p>
 */
public record DocumentBlock(
    String id,
    BlockType type,
    int pageNumber,
    int order,
    String text,
    String markdown,
    String html,
    double[] bbox,
    List<String> headingPath,
    String assetPath,
    Map<String, String> metadata,
    BlockQuality quality
) {

    public enum BlockType {
        HEADING, TEXT, TABLE, IMAGE, EQUATION, CODE, LIST,
        HEADER, FOOTER, PAGE_NUMBER, UNKNOWN
    }

    public enum BlockQuality {
        ACCEPTED, DEGRADED, REJECTED
    }

    public DocumentBlock {
        if (quality == null) {
            quality = BlockQuality.ACCEPTED;
        }
    }
}
