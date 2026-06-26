package com.winning.ihs.agentrt.core.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.ModelOptionsUtils;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.openai.api.OpenAiStreamFunctionCallingHelper;
import org.springframework.http.HttpHeaders;
import org.springframework.util.CollectionUtils;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 绕过 {@link OpenAiChatModel#stream(Prompt)} 与 {@link OpenAiApi#chatCompletionStream} 的
 * windowUntil+reduce 聚合，在裸 SSE 层按帧 merge tool arguments 并下发递增 {@link ChatResponse}。
 */
final class OpenAiIncrementalToolArgsStream {

    private static final Logger log = LoggerFactory.getLogger(OpenAiIncrementalToolArgsStream.class);
    private static final OpenAiStreamFunctionCallingHelper STREAM_HELPER = new OpenAiStreamFunctionCallingHelper();

    private OpenAiIncrementalToolArgsStream() {}

    static Flux<ChatResponse> stream(OpenAiChatModel model, Prompt prompt) throws ReflectiveOperationException {
        Prompt requestPrompt = invoke(model, "buildRequestPrompt", new Class[]{Prompt.class}, prompt);
        OpenAiApi.ChatCompletionRequest request = invoke(model, "createRequest",
                new Class[]{Prompt.class, boolean.class}, requestPrompt, true);
        MultiValueMap<String, String> headers = invoke(model, "getAdditionalHttpHeaders",
                new Class[]{Prompt.class}, requestPrompt);
        OpenAiApi api = field(model, "openAiApi");

        if (request.outputModalities() != null
                && request.outputModalities().contains(OpenAiApi.OutputModality.AUDIO)) {
            throw new IllegalArgumentException("Audio output is not supported for streaming requests.");
        }
        if (request.audioParameters() != null) {
            throw new IllegalArgumentException("Audio parameters are not supported for streaming requests.");
        }

        Flux<OpenAiApi.ChatCompletionChunk> chunks = rawSseChunks(api, request, headers);
        ConcurrentHashMap<String, String> roleMap = new ConcurrentHashMap<>();
        AtomicReference<OpenAiApi.ChatCompletionChunk> mergedToolChunk = new AtomicReference<>();
        AtomicBoolean toolStreamOpen = new AtomicBoolean(false);

        return chunks.concatMap(chunk -> {
            try {
                if (STREAM_HELPER.isStreamingToolFunctionCall(chunk)) {
                    toolStreamOpen.set(true);
                    OpenAiApi.ChatCompletionChunk merged = mergedToolChunk.updateAndGet(prev ->
                            prev == null ? chunk : STREAM_HELPER.merge(prev, chunk));
                    OpenAiApi.ChatCompletion completion = STREAM_HELPER.chunkToChatCompletion(merged);
                    return Mono.just(toChatResponse(model, completion, request, roleMap));
                }
                if (toolStreamOpen.get()) {
                    OpenAiApi.ChatCompletionChunk merged = mergedToolChunk.updateAndGet(prev ->
                            prev == null ? chunk : STREAM_HELPER.merge(prev, chunk));
                    if (STREAM_HELPER.isStreamingToolFunctionCallFinish(chunk)) {
                        toolStreamOpen.set(false);
                        mergedToolChunk.set(null);
                        OpenAiApi.ChatCompletion completion = STREAM_HELPER.chunkToChatCompletion(merged);
                        return Mono.just(toChatResponse(model, completion, request, roleMap));
                    }
                    // 工具流进行中：忽略无 tool delta 的中间帧（如空 choices）
                    return Mono.empty();
                }
                if (!isPassthroughChunk(chunk)) {
                    return Mono.empty();
                }
                OpenAiApi.ChatCompletion completion = STREAM_HELPER.chunkToChatCompletion(chunk);
                return Mono.just(toChatResponse(model, completion, request, roleMap));
            } catch (ReflectiveOperationException e) {
                return Mono.error(e);
            }
        }).doOnError(e -> log.warn("Incremental tool-args stream error: {}", e.getMessage()));
    }

    /**
     * 与 {@link OpenAiApi#chatCompletionStream} 相同请求，但在 windowUntil/reduce 之前取帧。
     */
    static Flux<OpenAiApi.ChatCompletionChunk> rawSseChunks(OpenAiApi api,
                                                              OpenAiApi.ChatCompletionRequest request,
                                                              MultiValueMap<String, String> extraHeaders)
            throws ReflectiveOperationException {
        WebClient webClient = field(api, "webClient");
        String completionsPath = field(api, "completionsPath");

        return webClient.post()
                .uri(completionsPath)
                .headers(httpHeaders -> {
                    try {
                        if (extraHeaders != null) {
                            httpHeaders.addAll(extraHeaders);
                        }
                        invoke(api, "addDefaultHeadersIfMissing", new Class[]{HttpHeaders.class}, httpHeaders);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException("Failed to prepare OpenAI HTTP headers", e);
                    }
                })
                .bodyValue(request)
                .retrieve()
                .bodyToFlux(String.class)
                .takeUntil("[DONE]"::equals)
                .filter(line -> line != null && !line.isBlank() && !"[DONE]".equals(line.trim()))
                .mapNotNull(OpenAiIncrementalToolArgsStream::parseSseDataLine);
    }

    static OpenAiApi.ChatCompletionChunk parseSseDataLine(String line) {
        if (line == null || line.isBlank()) {
            return null;
        }
        String data = line.trim();
        if (data.startsWith("data:")) {
            data = data.substring(5).trim();
        }
        if (data.isEmpty() || "[DONE]".equals(data)) {
            return null;
        }
        try {
            return ModelOptionsUtils.jsonToObject(data, OpenAiApi.ChatCompletionChunk.class);
        } catch (Exception e) {
            log.debug("Skip unparsable SSE data line: {}", e.getMessage());
            return null;
        }
    }

    private static boolean isPassthroughChunk(OpenAiApi.ChatCompletionChunk chunk) {
        if (chunk == null || CollectionUtils.isEmpty(chunk.choices())) {
            return chunk != null && chunk.usage() != null;
        }
        var choice = chunk.choices().get(0);
        if (choice == null || choice.delta() == null) {
            return chunk.usage() != null;
        }
        var delta = choice.delta();
        if (StringUtils.hasText(delta.reasoningContent())) {
            return true;
        }
        if (delta.content() != null && !delta.content().isEmpty()) {
            return true;
        }
        return chunk.usage() != null;
    }

    private static ChatResponse toChatResponse(OpenAiChatModel model,
                                               OpenAiApi.ChatCompletion completion,
                                               OpenAiApi.ChatCompletionRequest request,
                                               ConcurrentHashMap<String, String> roleMap)
            throws ReflectiveOperationException {
        String id = completion.id() == null ? "NO_ID" : completion.id();
        List<Generation> generations = completion.choices().stream().map(choice -> {
            try {
                if (choice.message().role() != null) {
                    roleMap.putIfAbsent(id, choice.message().role().name());
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> metadata = Map.of(
                        "id", id,
                        "role", roleMap.getOrDefault(id, ""),
                        "index", choice.index() != null ? choice.index() : 0,
                        "finishReason", invoke(model, "getFinishReasonJson",
                                new Class[]{OpenAiApi.ChatCompletionFinishReason.class}, choice.finishReason()),
                        "refusal", StringUtils.hasText(choice.message().refusal()) ? choice.message().refusal() : "",
                        "annotations", choice.message().annotations() != null ? choice.message().annotations() : List.of(),
                        "reasoningContent", choice.message().reasoningContent() != null
                                ? choice.message().reasoningContent() : "");
                return (Generation) invoke(model, "buildGeneration",
                        new Class[]{OpenAiApi.ChatCompletion.Choice.class, Map.class,
                                OpenAiApi.ChatCompletionRequest.class},
                        choice, metadata, request);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }).toList();

        OpenAiApi.Usage usage = completion.usage();
        Usage currentUsage = usage != null
                ? new org.springframework.ai.chat.metadata.DefaultUsage(usage.promptTokens(), usage.completionTokens(),
                usage.totalTokens(), usage)
                : new org.springframework.ai.chat.model.MessageAggregator.DefaultUsage(0, 0, 0);
        org.springframework.ai.chat.metadata.ChatResponseMetadata metadata = invoke(model, "from",
                new Class[]{OpenAiApi.ChatCompletion.class,
                        org.springframework.ai.chat.metadata.RateLimit.class,
                        Usage.class},
                completion, null, currentUsage);
        return new ChatResponse(generations, metadata);
    }

    @SuppressWarnings("unchecked")
    private static <T> T invoke(Object target, String method, Class<?>[] paramTypes, Object... args)
            throws ReflectiveOperationException {
        Method m = target.getClass().getDeclaredMethod(method, paramTypes);
        m.setAccessible(true);
        return (T) m.invoke(target, args);
    }

    @SuppressWarnings("unchecked")
    private static <T> T field(Object target, String name) throws ReflectiveOperationException {
        var f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(target);
    }
}
