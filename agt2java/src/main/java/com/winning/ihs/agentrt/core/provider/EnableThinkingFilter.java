package com.winning.ihs.agentrt.core.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.reactivestreams.Publisher;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferFactory;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.http.client.reactive.ClientHttpRequest;
import org.springframework.web.reactive.function.BodyInserter;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.http.ReactiveHttpOutputMessage;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * WebClient ExchangeFilterFunction — 拦截 /chat/completions 请求，
 * 将请求体 JSON 反序列化后注入 "enable_thinking": true 字段。
 * 包含内部类 BodyCapture 用于捕获 BodyInserter 写入的 DataBuffer。
 * 从 ChatModelFactory 提取。
 */
class EnableThinkingFilter implements ExchangeFilterFunction {
    private static final Logger log = LoggerFactory.getLogger(EnableThinkingFilter.class);
    private static final Logger httpLog = LoggerFactory.getLogger("llm.http");
    private static final ObjectMapper mapper = new ObjectMapper();

    /** logs.llm.httplog 开关 — 由 ChatModelFactory 注入 */
    private final boolean logHttp;
    /** 是否注入 enable_thinking — 由 ChatModelFactory 注入 */
    private final boolean enableThinking;

    EnableThinkingFilter(boolean logHttp, boolean enableThinking) {
        this.logHttp = logHttp;
        this.enableThinking = enableThinking;
    }

    @Override
    public Mono<ClientResponse> filter(ClientRequest request, ExchangeFunction next) {
        if (!request.url().getPath().endsWith("/chat/completions")) {
            return next.exchange(request);
        }

        String url = request.url().toString();
        BodyInserter<?, ? super ClientHttpRequest> originalBody = request.body();

        BodyInserter<Void, ClientHttpRequest> wrappedBody = buildWrappedBody(originalBody, request);

        ClientRequest modifiedRequest = ClientRequest.from(request)
                .body(wrappedBody)
                .build();

        Mono<ClientResponse> responseMono = next.exchange(modifiedRequest);

        // streaming 响应开始标记
        if (logHttp) {
            httpLog.info("[LLM-HTTP-RES-STREAM-START] url={} (streaming response started)", url);
        }

        return responseMono;
    }

    /**
     * 构造包装后的 BodyInserter：捕获原始请求体 → 注入 enable_thinking → 写入实际输出流。
     */
    private BodyInserter<Void, ClientHttpRequest> buildWrappedBody(
            BodyInserter<?, ? super ClientHttpRequest> originalBody,
            ClientRequest request) {

        return (outputMessage, context) -> {
            BodyCapture capture = new BodyCapture();

            @SuppressWarnings({"unchecked", "rawtypes"})
            BodyInserter<?, ReactiveHttpOutputMessage> rawBody =
                    (BodyInserter) originalBody;

            // 第一步：把原始 body 写入捕获器，拿到字节数组
            Mono<byte[]> capturedBytesMono = rawBody.insert(capture, context)
                    .then(Mono.fromCallable(capture::getBodyBytes));

            // 第二步：处理字节（记日志 + 注入 enable_thinking），异常时降级为 null
            Mono<byte[]> processedBytesMono = capturedBytesMono
                    .map(bytes -> processRequestBody(bytes, request))
                    .onErrorResume(e -> {
                        log.warn("EnableThinkingFilter: body capture failed, "
                                + "proceeding without enable_thinking: {}", e.getMessage());
                        return Mono.just((byte[]) null);
                    });

            // 第三步：把处理后的字节写入实际 HTTP 输出流；若为 null 则回退到原始 body
            return processedBytesMono.flatMap(modifiedBytes -> {
                if (modifiedBytes == null) {
                    return originalBody.insert(outputMessage, context);
                }
                return writeBytesToOutput(outputMessage, modifiedBytes);
            });
        };
    }

    /**
     * 处理请求体字节：记录 HTTP 日志（若开启）并注入 enable_thinking 字段。
     * 处理失败时返回 null，调用方会回退到原始请求体。
     */
    private byte[] processRequestBody(byte[] originalBytes, ClientRequest request) {
        try {
            if (logHttp) {
                String method = request.method().name();
                String url = request.url().toString();
                String safeHeaders = formatSafeHeaders(request);
                httpLog.info("[LLM-HTTP-REQ-STREAM] method={} url={} headers=[{}]",
                        method, url, safeHeaders);
                LlmHttpLogFormatter.logPrettyBody("[LLM-HTTP-REQ-STREAM-BODY]", originalBytes);
            }

            Map<String, Object> bodyMap = mapper.readValue(originalBytes,
                    new TypeReference<Map<String, Object>>() {});
            if (enableThinking) {
                bodyMap.put("enable_thinking", true);
            }
            return mapper.writeValueAsBytes(bodyMap);
        } catch (Exception e) {
            log.warn("EnableThinkingFilter: failed to inject enable_thinking: {}",
                    e.getMessage());
            return null;
        }
    }

    /**
     * 格式化请求头用于日志输出，过滤掉 Authorization 避免泄露凭证。
     */
    private String formatSafeHeaders(ClientRequest request) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, List<String>> entry : request.headers().entrySet()) {
            if (entry.getKey().equalsIgnoreCase("Authorization")) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(entry.getKey()).append("=").append(entry.getValue());
        }
        return sb.toString();
    }

    /**
     * 把字节数组写入 ReactiveHttpOutputMessage。
     */
    private Mono<Void> writeBytesToOutput(ReactiveHttpOutputMessage outputMessage, byte[] bytes) {
        DataBuffer buf = outputMessage.bufferFactory().wrap(bytes);
        return outputMessage.writeWith(Mono.just(buf));
    }

    /**
     * 内部类：实现 ReactiveHttpOutputMessage 来捕获 BodyInserter 写入的 DataBuffer。
     */
    private static class BodyCapture implements ReactiveHttpOutputMessage {
        private final DataBufferFactory bufFactory = new DefaultDataBufferFactory();
        private final List<DataBuffer> buffers = new ArrayList<>();
        private volatile boolean committed = false;

        @Override
        public DataBufferFactory bufferFactory() {
            return bufFactory;
        }

        @Override
        @SuppressWarnings("unchecked")
        public Mono<Void> writeWith(Publisher<? extends DataBuffer> body) {
            return DataBufferUtils.join(body)
                    .doOnNext(buf -> {
                        buffers.add(buf);
                        committed = true;
                    })
                    .then();
        }

        @Override
        @SuppressWarnings("unchecked")
        public Mono<Void> writeAndFlushWith(
                Publisher<? extends Publisher<? extends DataBuffer>> body) {
            return writeWith(Flux.from(body).flatMap(Flux::from));
        }

        @Override
        public Mono<Void> setComplete() {
            return Mono.empty();
        }

        @Override
        public boolean isCommitted() {
            return committed;
        }

        @Override
        public void beforeCommit(Supplier<? extends Mono<Void>> action) {
        }

        @Override
        public org.springframework.http.HttpHeaders getHeaders() {
            return new org.springframework.http.HttpHeaders();
        }

        byte[] getBodyBytes() {
            DataBuffer joined = bufFactory.join(buffers);
            byte[] bytes = new byte[joined.readableByteCount()];
            joined.read(bytes);
            DataBufferUtils.release(joined);
            return bytes;
        }
    }
}
