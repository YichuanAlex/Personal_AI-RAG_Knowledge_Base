package com.winning.ihs.agentrt.rag.spi;

import java.util.List;
import java.util.Map;

/**
 * 文档解析引擎 —— 一个引擎可处理多种 MIME，输出统一 ParsedArtifact。
 * 对应 WeKnora DocReader + Docling DocumentConverter 的合体抽象。
 */
public interface ParserEngine {

    /** 引擎标识，如 "pdfbox" / "docling" / "mineru" */
    String name();

    /** 引擎版本，如 "2.110.0" */
    String version();

    /** 支持的 MIME 类型列表 */
    List<String> supportedMimeTypes();

    /** 引擎是否在当前环境可用。不可用的引擎会被注册表跳过。 */
    default boolean isAvailable() { return true; }

    /** 实时健康探测(区别于构造期一次性 isAvailable)。默认回退到 isAvailable。 */
    default boolean healthCheck() { return isAvailable(); }

    /** 面向运维/前端的人类可读描述,如后端地址、模型名。 */
    default String description() { return name() + " " + version(); }

    /**
     * 解析文档原始字节 → 统一中间态产物。
     * 失败不要抛异常，通过 ParsedArtifact.status 反映。
     */
    ParsedArtifact parse(byte[] rawBytes, String fileName, String mimeType,
                         Map<String, Object> processConfig);
}
