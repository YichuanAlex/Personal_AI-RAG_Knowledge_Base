package com.winning.ihs.agentrt.core.provider;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import reactor.core.publisher.Flux;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.InvalidPathException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 原生 Spring AI 实证测试：
 * 不经过本项目 ChatService/Session/GlobalBus 封装链路，
 * 直接观察 ChatModel.stream() 返回的 tool-call 参数形态。
 *
 * <p>实测结论（DashScope compatible-mode，2026-05-22）：
 * <ul>
 *   <li>glm-5.1：1 chunk 完整返回（23KB），无增量拼接</li>
 *   <li>deepseek-v4-pro：1 chunk 完整返回（19KB），无增量拼接</li>
 *   <li>qwen3.6-plus：1 chunk 完整返回（14KB），无增量拼接</li>
 * </ul>
 * 三种模型均表现为单 chunk。注意这可能是 Spring AI MessageAggregator
 * 层面的聚合行为——底层 SSE 的 tool-call delta 被 Spring AI 合并后再 emit，
 * 而非模型本身不支持增量。是否真的需要对接裸 SSE 来捕获增量，
 * 需要进一步用 raw HTTP 抓包验证。
 *
 * <p>代码设计结论（供 StreamDispatch / ToolCallExecutor 参考）：
 * 虽然当前 Spring AI ChatModel 层表现为单 chunk，但下游拼接逻辑
 * 仍需保留（其他平台如原生 OpenAI 可能存在增量），不应假设
 * "第一个 chunk 就是完整 JSON"。
 */
class SpringAiRawToolArgsStreamingTest {

    /**
     * 实时观察 tool-call 参数的流式形态。
     * 默认使用 glm-5.1（与 application.yml 一致），
     * 可通过 SPRING_AI_EVIDENCE_MODEL 环境变量切换模型对比。
     *
     * <p>目前实测三种模型均单 chunk 返回，如需验证真正的增量行为，
     * 可能需要绕过 Spring AI MessageAggregator，直接抓原生 SSE 流。
     */
    @Test
    void shouldObserveWriteToolArgsStreaming() {
        String apiKey = firstNonBlank(
                System.getenv("DASHSCOPE_API_KEY"),
                System.getenv("OPENAI_API_KEY"),
                loadApiKeyFromApplicationYaml()
        );
        assumeTrue(apiKey != null && !apiKey.isBlank(),
                "缺少 DASHSCOPE_API_KEY/OPENAI_API_KEY，跳过原生 Spring AI 实证测试");

        String rawBaseUrl = firstNonBlank(
                System.getenv("SPRING_AI_EVIDENCE_BASE_URL"),
                "https://dashscope.aliyuncs.com/compatible-mode/v1"
        );
        String modelName = firstNonBlank(
                System.getenv("SPRING_AI_EVIDENCE_MODEL"),
                "glm-5.1"
        );

        BaseUrlParts urlParts = splitBaseUrl(rawBaseUrl);
        OpenAiApi api = OpenAiApi.builder()
                .apiKey(apiKey)
                .baseUrl(urlParts.baseUrl())
                .completionsPath(urlParts.completionsPath())
                .build();
        ChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(OpenAiChatOptions.builder().model(modelName).build())
                .build();

        ToolCallback[] callbacks = ToolCallbacks.from(new ProbeWriteTool());
        List<ToolCallback> callbackList = new ArrayList<>();
        for (ToolCallback callback : callbacks) {
            if (callback != null) {
                callbackList.add(callback);
            }
        }
        ToolCallingChatOptions options = ToolCallingChatOptions.builder()
                .model(modelName)
                .toolCallbacks(callbackList)
                .internalToolExecutionEnabled(false)
                .build();

        String ask = """
                请调用 write 工具创建文件 /tmp/stream-check.md，
                写入一篇约 10000 字的中文 Markdown 长文。
                主题不限，可以是技术文章、小说章节、行业分析等。
                只调用工具，不要输出工具之外的任何文本。
                """;
        Prompt prompt = new Prompt(List.of(new UserMessage(ask)), options);

        observeWriteToolArgsStreaming(chatModel, modelName, options, prompt, false);
    }

    /**
     * 使用 {@link IncrementalToolArgsChatModel} 包装后，应能收到多 chunk 递增 arguments。
     */
    @Test
    void shouldObserveIncrementalWriteToolArgsWithWrapper() {
        String apiKey = firstNonBlank(
                System.getenv("DASHSCOPE_API_KEY"),
                System.getenv("OPENAI_API_KEY"),
                loadApiKeyFromApplicationYaml(),
                loadApiKeyFromAgentrtDefaults()
        );
        assumeTrue(apiKey != null && !apiKey.isBlank(),
                "缺少 DASHSCOPE_API_KEY/OPENAI_API_KEY，跳过增量包装实证测试");

        String rawBaseUrl = firstNonBlank(
                System.getenv("SPRING_AI_EVIDENCE_BASE_URL"),
                "https://wincode.winning.com.cn/ai/v1"
        );
        String modelName = firstNonBlank(
                System.getenv("SPRING_AI_EVIDENCE_MODEL"),
                "glm-5.1"
        );

        BaseUrlParts urlParts = splitBaseUrl(rawBaseUrl);
        OpenAiApi api = OpenAiApi.builder()
                .apiKey(apiKey)
                .baseUrl(urlParts.baseUrl())
                .completionsPath(urlParts.completionsPath())
                .build();
        OpenAiChatModel delegate = OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(OpenAiChatOptions.builder().model(modelName).build())
                .build();
        ChatModel chatModel = new IncrementalToolArgsChatModel(delegate);

        ToolCallback[] callbacks = ToolCallbacks.from(new ProbeWriteTool());
        List<ToolCallback> callbackList = new ArrayList<>();
        for (ToolCallback callback : callbacks) {
            if (callback != null) {
                callbackList.add(callback);
            }
        }
        ToolCallingChatOptions options = ToolCallingChatOptions.builder()
                .model(modelName)
                .toolCallbacks(callbackList)
                .internalToolExecutionEnabled(false)
                .build();

        String ask = """
                请调用 write 工具创建文件 /tmp/stream-check.md，
                写入一篇约 10000 字的中文 Markdown 长文。
                主题不限，可以是技术文章、小说章节、行业分析等。
                只调用工具，不要输出工具之外的任何文本。
                """;
        Prompt prompt = new Prompt(List.of(new UserMessage(ask)), options);

        observeWriteToolArgsStreaming(chatModel, modelName, options, prompt, true);
    }

    private void observeWriteToolArgsStreaming(ChatModel chatModel, String modelName,
                                               ToolCallingChatOptions options, Prompt prompt,
                                               boolean expectIncremental) {
        System.out.println();
        System.out.println("╔══════════════════════════════════════════════════════════════╗");
        System.out.println("║  实时观察 tool-call 参数增量流式过程                       ║");
        System.out.println("║  model=" + padRight(modelName, 50) + " ║");
        System.out.println("╚══════════════════════════════════════════════════════════════╝");
        System.out.println();

        List<ToolChunk> toolChunks = new ArrayList<>();
        Flux<ChatResponse> flux = chatModel.stream(prompt);
        final int[] chunkIndex = {0};
        final int[] prevContentLen = {0};

        try {
            flux.timeout(Duration.ofMinutes(5)).doOnNext(resp -> {
                int idx = chunkIndex[0]++;
                if (resp.getResult() == null || resp.getResult().getOutput() == null) {
                    return;
                }
                AssistantMessage output = resp.getResult().getOutput();
                List<AssistantMessage.ToolCall> calls = output.getToolCalls();
                if (calls == null || calls.isEmpty()) {
                    return;
                }
                for (AssistantMessage.ToolCall call : calls) {
                    String args = call.arguments() == null ? "" : call.arguments();
                    int contentLen = extractPartialContentLength(args);
                    int delta = contentLen - prevContentLen[0];
                    prevContentLen[0] = contentLen;

                    toolChunks.add(new ToolChunk(
                            idx,
                            call.id(),
                            call.name(),
                            args.length(),
                            contentLen
                    ));

                    String tail = extractContentTail(args, 60);
                    String displayTail = tail.isEmpty() ? "(content 尚未出现)" : tail;
                    System.out.printf("═══ Chunk #%-4d | args=%-6dB | content=%-6dB | Δ+%-5d ═══%n",
                            idx, args.length(), contentLen, delta);
                    System.out.println("   content 尾部: ..." + displayTail);
                }
            }).blockLast();
        } catch (RuntimeException e) {
            if (containsTimeout(e)) {
                fail("API 超时（5 分钟），模型=" + modelName + "，chunks 已收到=" + toolChunks.size());
            }
            throw e;
        }

        System.out.println();
        System.out.println("══════════════════════════════════════════════════════════════");
        System.out.println("  流式结束，汇总分析");
        System.out.println("══════════════════════════════════════════════════════════════");
        System.out.println();

        assertThat(toolChunks)
                .as("原生 Spring AI 流式返回中应出现 write tool-call")
                .isNotEmpty();

        Map<String, List<ToolChunk>> byCallId = new LinkedHashMap<>();
        for (ToolChunk chunk : toolChunks) {
            byCallId.computeIfAbsent(chunk.callId(), k -> new ArrayList<>()).add(chunk);
        }

        System.out.println("[RAW-EVIDENCE] model=" + modelName
                + ", toolCalls=" + byCallId.size()
                + ", totalChunks=" + toolChunks.size());

        for (Map.Entry<String, List<ToolChunk>> entry : byCallId.entrySet()) {
            List<ToolChunk> chunks = entry.getValue();
            LinkedHashSet<Integer> argLens = new LinkedHashSet<>();
            LinkedHashSet<Integer> contentLens = new LinkedHashSet<>();
            for (ToolChunk c : chunks) {
                argLens.add(c.argumentsLength());
                contentLens.add(c.contentLength());
            }

            String toolName = chunks.get(0).toolName();
            int eventCount = chunks.size();
            boolean singleChunk = eventCount == 1;
            boolean argsIncremental = argLens.size() > 1;
            int maxContentLen = contentLens.stream().mapToInt(Integer::intValue).max().orElse(0);

            System.out.println("[RAW-EVIDENCE]   callId=" + entry.getKey()
                    + " tool=" + toolName
                    + " events=" + eventCount
                    + " singleChunk=" + singleChunk
                    + " argsIncremental=" + argsIncremental
                    + " contentLenTrans=" + contentLens.size());
            System.out.println("[RAW-EVIDENCE]     argumentsLens=" + argLens
                    + " contentLens=" + contentLens);

            int maxArgsLen = chunks.stream().mapToInt(ToolChunk::argumentsLength).max().orElse(0);
            assertThat(maxArgsLen)
                    .as("tool-call 参数最终不能为空")
                    .isGreaterThan(0);

            printGrowthCurve(chunks, maxContentLen);
        }

        if (expectIncremental) {
            assertThat(toolChunks.size())
                    .as("IncrementalToolArgsChatModel 应下发多 chunk tool arguments")
                    .isGreaterThan(1);
            boolean anyIncremental = byCallId.values().stream()
                    .anyMatch(chunks -> chunks.stream().map(ToolChunk::argumentsLength).distinct().count() > 1);
            assertThat(anyIncremental)
                    .as("arguments 长度应随流式递增")
                    .isTrue();
        }
    }

    private static void printGrowthCurve(List<ToolChunk> chunks, int maxContentLen) {
        if (chunks.size() <= 1) {
            System.out.println("   (单 chunk，无增长曲线)");
            return;
        }

        System.out.println();
        System.out.println("   content 增长曲线:");
        int maxBar = 60;

        String prevCallId = null;
        for (ToolChunk c : chunks) {
            if (!c.callId().equals(prevCallId)) {
                prevCallId = c.callId();
            }
            int barLen = maxContentLen > 0
                    ? (int) ((long) c.contentLength() * maxBar / maxContentLen)
                    : 0;
            String bar = "█".repeat(Math.max(0, barLen));
            System.out.printf("   chunk %3d: [%6dB] %s%n",
                    c.chunkIndex(), c.contentLength(), bar);
        }
        System.out.println();
    }

    /**
     * 提取 partial JSON 中 "content" 字段的尾部文本，用于实时预览。
     *
     * @param rawArgs 当前 chunk 的 arguments 原始 JSON（可能不完整）
     * @param tailLen 要提取的尾部字符数
     */
    private static String extractContentTail(String rawArgs, int tailLen) {
        if (rawArgs == null || rawArgs.isEmpty()) {
            return "";
        }
        String content = extractContentField(rawArgs);
        if (content.isEmpty()) {
            return "";
        }
        if (content.length() <= tailLen) {
            return content;
        }
        return content.substring(content.length() - tailLen);
    }

    private static int extractPartialContentLength(String rawArgs) {
        String content = extractContentField(rawArgs);
        return content.length();
    }

    /**
     * 从可能不完整的 JSON 片段中提取 "content" 字段的值。
     * 对增量流式场景做了容错处理 — JSON 可能缺闭合引号、缺闭合大括号等。
     */
    private static String extractContentField(String rawArgs) {
        if (rawArgs == null || rawArgs.isEmpty()) {
            return "";
        }
        int keyPos = rawArgs.indexOf("\"content\"");
        if (keyPos < 0) {
            return "";
        }
        int colonPos = rawArgs.indexOf(':', keyPos);
        if (colonPos < 0) {
            return "";
        }
        int startQuote = rawArgs.indexOf('"', colonPos + 1);
        if (startQuote < 0) {
            return "";
        }
        int i = startQuote + 1;
        StringBuilder sb = new StringBuilder();
        boolean escaped = false;
        while (i < rawArgs.length()) {
            char ch = rawArgs.charAt(i);
            if (escaped) {
                escaped = false;
                sb.append(ch);
            } else if (ch == '\\') {
                escaped = true;
            } else if (ch == '"') {
                break;
            } else {
                sb.append(ch);
            }
            i++;
        }
        return sb.toString();
    }

    private static BaseUrlParts splitBaseUrl(String rawBaseUrl) {
        String defaultPath = "/v1/chat/completions";
        try {
            URI uri = new URI(rawBaseUrl);
            String rawPath = uri.getRawPath();
            if (rawPath != null && !rawPath.isEmpty() && !"/".equals(rawPath)) {
                String root = new URI(uri.getScheme(), uri.getAuthority(), "/", null, null).toString();
                // 路径已含 /v1 时只追加 /chat/completions，避免 /v1/v1 重复
                String suffix = rawPath.endsWith("/v1") ? "/chat/completions" : "/v1/chat/completions";
                return new BaseUrlParts(root, rawPath + suffix);
            }
            return new BaseUrlParts(rawBaseUrl, defaultPath);
        } catch (URISyntaxException e) {
            return new BaseUrlParts(rawBaseUrl, defaultPath);
        }
    }

    private static boolean containsTimeout(Throwable t) {
        Throwable current = t;
        while (current != null) {
            if (current instanceof TimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static String loadApiKeyFromAgentrtDefaults() {
        try {
            Path[] candidates = {
                    Path.of(System.getProperty("user.dir"), "src", "main", "resources", "agentrt",
                            "agentrt-default.properties"),
                    Path.of(System.getProperty("user.dir"), "agt2java", "src", "main", "resources", "agentrt",
                            "agentrt-default.properties"),
            };
            for (Path path : candidates) {
                if (!Files.exists(path)) {
                    continue;
                }
                for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (!trimmed.contains("apiKey=")) {
                        continue;
                    }
                    int eq = trimmed.indexOf('=');
                    String value = trimmed.substring(eq + 1).trim();
                    if (value.startsWith("sk-") && !value.contains("${")) {
                        return value;
                    }
                    int sk = value.indexOf("sk-");
                    if (sk >= 0) {
                        int end = value.indexOf('}', sk);
                        return end > sk ? value.substring(sk, end) : value.substring(sk);
                    }
                }
            }
            return null;
        } catch (InvalidPathException | SecurityException | java.io.IOException ignore) {
            return null;
        }
    }

    private static String loadApiKeyFromApplicationYaml() {
        try {
            Path path = resolveAppYamlPath();
            if (path == null || !Files.exists(path)) {
                return null;
            }
            String yaml = Files.readString(path, StandardCharsets.UTF_8);
            String[] lines = yaml.split("\\R");
            for (String line : lines) {
                String trimmed = line.trim();
                if (!trimmed.startsWith("apiKey:")) {
                    continue;
                }
                String value = trimmed.substring("apiKey:".length()).trim();
                if (value.startsWith("sk-")) {
                    return value;
                }
            }
            return null;
        } catch (InvalidPathException | SecurityException | java.io.IOException ignore) {
            return null;
        }
    }

    /**
     * 从多个可能的位置查找 application.yml。
     * Maven 测试的 user.dir 可能是仓库根而不是 agt2java 子目录。
     */
    private static Path resolveAppYamlPath() {
        String userDir = System.getProperty("user.dir");
        Path[] candidates = {
            Path.of(userDir, "src", "main", "resources", "application.yml"),
            Path.of(userDir, "agt2java", "src", "main", "resources", "application.yml"),
            Path.of(userDir, "agentrt", "agt2java", "src", "main", "resources", "application.yml"),
        };
        for (Path p : candidates) {
            if (Files.exists(p)) {
                return p;
            }
        }
        return candidates[0];
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static String padRight(String s, int n) {
        if (s.length() >= n) {
            return s;
        }
        return s + " ".repeat(n - s.length());
    }

    private record BaseUrlParts(String baseUrl, String completionsPath) {}

    private record ToolChunk(
            int chunkIndex,
            String callId,
            String toolName,
            int argumentsLength,
            int contentLength
    ) {}

    static class ProbeWriteTool {
        @Tool(name = "write", description = "Write content to a file")
        public String write(
                @ToolParam(description = "Absolute path") String path,
                @ToolParam(description = "File content") String content
        ) {
            return "ok";
        }
    }
}