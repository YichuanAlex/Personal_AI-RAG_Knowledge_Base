package com.winning.ihs.agentrt.core.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;

/** LLM HTTP 报文格式化输出 — 统一走 logback {@code llm.http} logger。 */
final class LlmHttpLogFormatter {

    private static final Logger HTTP_LOG = LoggerFactory.getLogger("llm.http");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private LlmHttpLogFormatter() {}

    static void logPrettyBody(String marker, byte[] body) {
        if (body == null || body.length == 0) {
            HTTP_LOG.info("{} (empty body)", marker);
            return;
        }
        String raw = new String(body, StandardCharsets.UTF_8);
        try {
            Object jsonObj = MAPPER.readValue(body, Object.class);
            String pretty = MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(jsonObj);
            HTTP_LOG.info("{}\n{}", marker, pretty);
        } catch (Exception ignored) {
            HTTP_LOG.info("{}\n{}", marker, raw);
        }
    }
}
