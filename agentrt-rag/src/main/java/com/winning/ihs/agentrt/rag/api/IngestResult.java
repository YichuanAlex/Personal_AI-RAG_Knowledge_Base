package com.winning.ihs.agentrt.rag.api;

import java.util.List;

/**
 * 摄入结果（含解析状态，便于前端展示进度与失败原因）。
 */
public record IngestResult(
        int docs,                       // 处理的文档数
        int chunks,                     // 生成的 chunk 数
        int embedded,                   // 成功 embedding 的 chunk 数
        String format,                  // 识别/解析后的格式：markdown/pdf/html/text
        int parsedChars,                // 解析后有效字符数
        String status,                  // 状态：success | partial | failed
        List<String> failures           // 失败信息列表
) {}