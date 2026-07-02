package com.winning.ihs.agentrt.rag.spi;

import java.util.List;

/**
 * 文档读取器 SPI —— 从字节数组解析为 {@link ParsedDocument}。
 *
 * <p>与 RagEmbedder / RagChunker / RagReranker 同层可插拔接口。
 * MIME 类型由 Tika 自动检测，ReaderRegistry 按 MIME 分发。
 * 失败返回 null（不抛异常），调用方降级到下一优先级的 Reader 或纯文本兜底。</p>
 *
 * @see ParsedDocument
 */
public interface RagDocumentReader {

    /**
     * 支持的 MIME 类型列表，如 {@code ["text/html", "application/xhtml+xml"]}。
     * 用于 ReaderRegistry 自动注册。返回空列表表示不参与自动注册（需手动注册）。
     */
    List<String> supportedMimeTypes();

    /**
     * 从字节数组解析文档。
     * @param rawBytes 原始字节（非 null，非空）
     * @param title    文档标题（可能为 null）
     * @param uri      文档来源 URI（可能为 null）
     * @return 解析后的文档；失败返回 null（调用方应降级处理）
     */
    ParsedDocument read(byte[] rawBytes, String title, String uri);
}
