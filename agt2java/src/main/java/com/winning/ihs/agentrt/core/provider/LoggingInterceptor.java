package com.winning.ihs.agentrt.core.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.StreamUtils;

import java.io.IOException;

/**
 * RestClient HTTP 拦截器 — 记录发送给 LLM API 的原始请求和响应 JSON。
 * 由 logs.llm.httplog 配置开关控制，默认关闭。
 */
public class LoggingInterceptor implements ClientHttpRequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger("llm.http");

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                          ClientHttpRequestExecution execution) throws IOException {
        String url = request.getURI().toString();

        // 过滤 Authorization header 不输出到日志
        HttpHeaders headers = request.getHeaders();
        String safeHeaders = headers.entrySet().stream()
                .filter(e -> !e.getKey().equalsIgnoreCase("Authorization"))
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(java.util.stream.Collectors.joining("; "));

        log.info("[LLM-HTTP-REQ] url={} headers=[{}]", url, safeHeaders);
        LlmHttpLogFormatter.logPrettyBody("[LLM-HTTP-REQ-BODY]", body);

        ClientHttpResponse response = execution.execute(request, body);

        byte[] respBody = StreamUtils.copyToByteArray(response.getBody());
        log.info("[LLM-HTTP-RES] status={}", response.getStatusCode().value());
        LlmHttpLogFormatter.logPrettyBody("[LLM-HTTP-RES-BODY]", respBody);

        return response;
    }
}