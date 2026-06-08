package com.winning.ihs.agentrt.core.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
    * 裸 SSE 实证测试（绕过 Spring AI 的 windowUntil+reduce 聚合层）
    * <p>直接用 java.net.http.HttpClient 调 DashScope OpenAI-compatible 流式接口
    * 逐行解析 SSE {@code data:} 帧，观察 tool-call arguments 是否跨多个 SSE 帧增量推送
    * <p>与 {@link SpringAiRawToolArgsStreamingTest} 的区别：
    * 后者走 Spring AI ChatModel.stream()，工具调用参数已被 OpenAiApi 内部聚合；
    * 本测试直接解析原始 SSE，能看到 API 真正的逐帧行为
 */
class SpringAiRawSseToolArgsTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void shouldObserveRawSseToolArgsIncremental() throws Exception {
        String apiKey = resolveApiKey();
        assumeTrue(apiKey != null && !apiKey.isBlank(),
                "缺少 API Key，跳过裸 SSE 实证测试");

        String modelName = firstNonBlank(
                System.getenv("SPRING_AI_EVIDENCE_MODEL"),
                "glm-5.1"
        );

        String ask = """
                请调用 write 工具创建文件 /tmp/stream-check.md，
                写入一篇约 10000 字的中文 Markdown 长文。
                主题不限，可以是技术文章、小说章节、行业分析等。
                只调用工具，不要输出工具之外的任何文本。
                """;

        String requestBody = buildChatCompletionRequest(modelName, ask);

        System.out.println();
        System.out.println("╔══════════════════════════════════════════════════════════════╗");
        System.out.println("║  裸 SSE 抓包 — 观察原始 tool-call arguments 增量          ║");
        System.out.println("║  model=" + padRight(modelName, 50) + " ║");
        System.out.println("╚══════════════════════════════════════════════════════════════╝");
        System.out.println("  (未出现 tool-call 的帧只打印缩写摘要)");
        System.out.println();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .timeout(Duration.ofMinutes(5))
                .build();

        HttpClient client = HttpClient.newHttpClient();
        HttpResponse<Stream<String>> response = client.send(request,
                HttpResponse.BodyHandlers.ofLines());

        if (response.statusCode() != 200) {
            fail("HTTP " + response.statusCode() + " — API Key 可能过期或无权限");
        }

        AtomicInteger sseIndex = new AtomicInteger(0);
        AtomicInteger toolCallFrameCount = new AtomicInteger(0);
        StringBuilder accumulatedArgs = new StringBuilder();
        List<Integer> argLengthsPerFrame = new ArrayList<>();

        try (Stream<String> lines = response.body()) {
            lines.forEach(line -> {
                int idx = sseIndex.incrementAndGet();

                if (line.isEmpty() || !line.startsWith("data:")) {
                    return;
                }

                String data = line.substring(5).strip();
                if (data.isEmpty()) {
                    return;
                }
                if ("[DONE]".equals(data)) {
                    System.out.println("   [SSE] 收到 [DONE]，流式结束");
                    return;
                }

                try {
                    JsonNode root = MAPPER.readTree(data);
                    JsonNode choices = root.path("choices");
                    if (choices.isEmpty()) {
                        return;
                    }

                    JsonNode delta = choices.get(0).path("delta");
                    if (delta.isMissingNode()) {
                        return;
                    }

                    JsonNode toolCalls = delta.path("tool_calls");
                    if (!toolCalls.isMissingNode() && !toolCalls.isEmpty()) {
                        toolCallFrameCount.incrementAndGet();
                        JsonNode function = toolCalls.get(0).path("function");
                        String argDelta = function.path("arguments").asText("");

                        if (!argDelta.isEmpty()) {
                            accumulatedArgs.append(argDelta);
                            int currentLen = accumulatedArgs.length();
                            argLengthsPerFrame.add(currentLen);

                            String tail = extractContentTail(accumulatedArgs.toString(), 50);
                            String displayTail = tail.isEmpty() ? "(content 尚未出现)" : tail;

                            System.out.printf("═══ SSE #%-4d | Δ+%-5d | 累计 args=%-6dB ═══%n",
                                    idx, argDelta.length(), currentLen);
                            System.out.println("   content 尾部: ..." + displayTail);
                        }
                    } else {
                        String contentDelta = delta.path("content").asText("");
                        String finishReason = choices.get(0).path("finish_reason").asText("");
                        if (!finishReason.isEmpty()) {
                            System.out.printf("   SSE #%d: finish_reason=%s%n", idx, finishReason);
                        } else if (!contentDelta.isEmpty()) {
                            int previewLen = Math.min(contentDelta.length(), 40);
                            String preview = contentDelta.substring(0, previewLen)
                                    .replace("\n", "\\n");
                            System.out.printf("   SSE #%d: content (%dB) \"%s...\"%n",
                                    idx, contentDelta.length(), preview);
                        }
                    }
                } catch (Exception e) {
                    System.out.printf("   SSE #%d: JSON 解析失败 — %s%n", idx, e.getMessage());
                }
            });
        }

        System.out.println();
        System.out.println("══════════════════════════════════════════════════════════════");
        System.out.println("  裸 SSE 流式结束，汇总分析");
        System.out.println("══════════════════════════════════════════════════════════════");
        System.out.println("  model=" + modelName);
        System.out.println("  总 SSE 帧数: " + sseIndex.get());
        System.out.println("  含 tool-call delta 的帧: " + toolCallFrameCount.get()
                + (toolCallFrameCount.get() > 1 ? "  ← 增量！" : "  ← 一次性完成"));
        System.out.println("  累计 arguments 长度: " + accumulatedArgs.length() + "B");

        if (toolCallFrameCount.get() > 1) {
            System.out.println();
            System.out.println("  ✅ 结论：原始 SSE 流确实支持 tool-call 增量推送！");
            System.out.println("     Spring AI 的 windowUntil+reduce 把 " + toolCallFrameCount.get()
                    + " 个帧合并成了 1 个 chunk。");

            if (!argLengthsPerFrame.isEmpty()) {
                System.out.println();
                System.out.println("  arguments 增长曲线:");
                int maxBar = 60;
                int maxLen = argLengthsPerFrame.get(argLengthsPerFrame.size() - 1);
                for (int i = 0; i < argLengthsPerFrame.size(); i++) {
                    int len = argLengthsPerFrame.get(i);
                    int barLen = maxLen > 0 ? (int) ((long) len * maxBar / maxLen) : 0;
                    String bar = "█".repeat(Math.max(0, barLen));
                    System.out.printf("  帧 %2d: [%6dB] %s%n", i + 1, len, bar);
                }
                System.out.println();
            }
        } else if (toolCallFrameCount.get() == 1) {
            System.out.println();
            System.out.println("  ❌ 结论：原始 SSE 也只推送了 1 个 tool-call delta 帧。");
            System.out.println("     该模型在 DashScope 上确实是一次性生成完整 tool-call 参数。");
        } else {
            System.out.println();
            System.out.println("  ⚠ 未收到任何 tool-call delta，流式过程可能异常。");
        }
    }

    private static String extractContentTail(String accumulatedArgs, int tailLen) {
        int keyPos = accumulatedArgs.indexOf("\"content\"");
        if (keyPos < 0) {
            return "";
        }
        int colonPos = accumulatedArgs.indexOf(':', keyPos);
        if (colonPos < 0) {
            return "";
        }
        int startQuote = accumulatedArgs.indexOf('"', colonPos + 1);
        if (startQuote < 0) {
            return "";
        }
        int i = startQuote + 1;
        StringBuilder sb = new StringBuilder();
        boolean escaped = false;
        while (i < accumulatedArgs.length()) {
            char ch = accumulatedArgs.charAt(i);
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
        String content = sb.toString();
        if (content.isEmpty()) {
            return "";
        }
        if (content.length() <= tailLen) {
            return content;
        }
        return content.substring(content.length() - tailLen);
    }

    private static String buildChatCompletionRequest(String model, String userMessage) {
        return """
                {
                  "model": "%s",
                  "stream": true,
                  "stream_options": {"include_usage": true},
                  "messages": [
                    {"role": "user", "content": "%s"}
                  ],
                  "tools": [
                    {
                      "type": "function",
                      "function": {
                        "name": "write",
                        "description": "Write content to a file",
                        "parameters": {
                          "type": "object",
                          "properties": {
                            "path": {
                              "type": "string",
                              "description": "Absolute path"
                            },
                            "content": {
                              "type": "string",
                              "description": "File content"
                            }
                          },
                          "required": ["path", "content"]
                        }
                      }
                    }
                  ]
                }""".formatted(
                escapeJson(model),
                escapeJson(userMessage)
        );
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private static String resolveApiKey() {
        String key = firstNonBlank(
                System.getenv("DASHSCOPE_API_KEY"),
                System.getenv("OPENAI_API_KEY")
        );
        if (key != null && !key.isBlank()) {
            return key;
        }
        return loadApiKeyFromApplicationYaml();
    }

    private static String loadApiKeyFromApplicationYaml() {
        try {
            Path path = resolveAppYamlPath();
            if (path == null || !Files.exists(path)) {
                return null;
            }
            String yaml = Files.readString(path);
            for (String line : yaml.split("\\R")) {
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
        } catch (Exception ignore) {
            return null;
        }
    }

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
        return null;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) return null;
        for (String v : values) {
            if (v != null && !v.isBlank()) return v;
        }
        return null;
    }

    private static String padRight(String s, int n) {
        if (s.length() >= n) return s;
        return s + " ".repeat(n - s.length());
    }
}