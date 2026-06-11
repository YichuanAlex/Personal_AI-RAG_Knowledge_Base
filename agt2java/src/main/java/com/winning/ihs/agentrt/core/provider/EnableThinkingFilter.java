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

    /** logs.llm.http 开关 — 由 ChatModelFactory 注入 */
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

        BodyInserter<Void, ClientHttpRequest> wrappedBody =
                (outputMessage, context) -> {
                    BodyCapture capture = new BodyCapture();
                    @SuppressWarnings({"unchecked", "rawtypes"})
                    BodyInserter<?, ReactiveHttpOutputMessage> rawBody =
                            (BodyInserter) originalBody;
                    return rawBody.insert(capture, context)
                            .then(Mono.fromCallable(() -> {
                                try {
                                    byte[] originalBytes = capture.getBodyBytes();

                                    // 如果 HTTP 日志开关打开，记录原始请求 JSON
                                    if (logHttp) {
                                        String reqJson = new String(originalBytes, java.nio.charset.StandardCharsets.UTF_8);
                                        String safeHeaders = request.headers().entrySet().stream()
                                                .filter(e -> !e.getKey().equalsIgnoreCase("Authorization"))
                                                .map(e -> e.getKey() + "=" + e.getValue())
                                                .collect(java.util.stream.Collectors.joining("; "));
                                        httpLog.info("[LLM-HTTP-REQ-STREAM] method={} url={} headers=[{}] body={}",
                                                request.method().name(), url, safeHeaders, truncate(reqJson, 50000));
                                        // 控制台输出格式化 JSON，方便开发调试
//                                        try {
//                                            Object jsonObj = mapper.readValue(originalBytes, Object.class);
//                                            System.out.println(mapper.writerWithDefaultPrettyPrinter().writeValueAsString(jsonObj));
//                                        } catch (Exception e) {
//                                            System.out.println(reqJson);
//                                        }
                                    }

                                    Map<String, Object> map = mapper.readValue(originalBytes,
                                            new TypeReference<Map<String, Object>>() {});
                                    if (enableThinking) {
                                        map.put("enable_thinking", true);
                                    }
                                    return mapper.writeValueAsBytes(map);
                                } catch (Exception e) {
                                    log.warn("EnableThinkingFilter: failed to inject enable_thinking: {}",
                                            e.getMessage());
                                    return null;
                                }
                            }))
                            .onErrorResume(e -> {
                                log.warn("EnableThinkingFilter: body capture failed, proceeding without enable_thinking: {}",
                                        e.getMessage());
                                return Mono.just((byte[]) null);
                            })
                            .flatMap(modifiedBytes -> {
                                if (modifiedBytes == null) {
                                    return originalBody.insert(outputMessage, context);
                                }
                                DataBuffer buf = outputMessage.bufferFactory().wrap(modifiedBytes);
                                return outputMessage.writeWith(Mono.just(buf));
                            });
                };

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

    private static String truncate(String text, int maxLen) {
        if (text == null) return "";
        if (text.length() <= maxLen) return text;
        return text.substring(0, maxLen) + "...(truncated)";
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