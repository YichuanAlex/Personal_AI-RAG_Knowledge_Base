package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.*;

/**
 * MinerU 外部解析器 —— 通过 HTTP 调用 FastAPI 服务。
 *
 * <p>调用协议（预留骨架）：
 *   POST http://host:port/tasks (multipart file)
 *   GET  http://host:port/tasks/{taskId}
 *   GET  http://host:port/tasks/{taskId}/result
 *
 * <p>输出 _content_list_v2.json → 映射为 List&lt;DocumentBlock&gt;。
 * 本阶段仅写骨架，不要求跑通。
 */
public class MinerUParserEngine implements ParserEngine {

    private static final Logger log = LoggerFactory.getLogger(MinerUParserEngine.class);

    private final String apiUrl;
    private final int timeoutSeconds;

    public MinerUParserEngine(String apiUrl, int timeoutSeconds) {
        this.apiUrl = apiUrl;
        this.timeoutSeconds = timeoutSeconds;
    }

    @Override
    public String name() { return "mineru"; }

    @Override
    public String version() { return "1.0"; }

    @Override
    public boolean isAvailable() { return false; }

    @Override
    public List<String> supportedMimeTypes() {
        return List.of("application/pdf");
    }

    @Override
    public ParsedArtifact parse(byte[] rawBytes, String fileName, String mimeType,
                                Map<String, Object> processConfig) {
        log.warn("MinerU parser engine is not yet implemented (skeleton only). apiUrl={}", apiUrl);
        return ParsedArtifact.failed(fileName, mimeType, name(), version(),
            "MinerU engine not yet implemented");
    }
}
