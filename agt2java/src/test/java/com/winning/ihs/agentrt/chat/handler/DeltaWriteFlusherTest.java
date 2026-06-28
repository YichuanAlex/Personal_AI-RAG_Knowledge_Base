package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DeltaWriteFlusherTest {

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        if (GlobalBus.INSTANCE == null) {
            GlobalBus.INSTANCE = new GlobalBus();
        }
    }

    @AfterEach
    void tearDown() {
        DeltaWriteFlusher.clearSession("ses_flush");
        WriteSessionState.clear("ses_flush");
    }

    @Test
    void maybeFlush_writesPartialContentToWorkspace() {
        InstanceContext.run(tempDir.toString(), () -> {
            try {
                ProcessorContext ctx = newCtx();
                String callId = "call_w1";
                ctx.getOrCreateToolCall(callId, "write");

                String content = "x".repeat(300);
                Map<String, Object> input = Map.of(
                        "filePath", "out/stream.md",
                        "content", content
                );
                DeltaWriteFlusher.maybeFlush(callId, "write", input, "{}", ctx);

                Path target = tempDir.resolve("out/stream.md");
                assertThat(Files.exists(target)).isTrue();
                assertThat(Files.readString(target)).isEqualTo(content);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void maybeFlush_skippedWhenContentTooShort() {
        InstanceContext.run(tempDir.toString(), () -> {
            try {
                ProcessorContext ctx = newCtx();
                String callId = "call_w2";
                ctx.getOrCreateToolCall(callId, "write");
                Map<String, Object> input = Map.of(
                        "filePath", "out/skip.md",
                        "content", "y".repeat(100)
                );
                DeltaWriteFlusher.maybeFlush(callId, "write", input, "{}", ctx);
                assertThat(Files.exists(tempDir.resolve("out/skip.md"))).isFalse();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void maybeFlush_overwritesWithLatestCumulativeContent() {
        InstanceContext.run(tempDir.toString(), () -> {
            try {
                ProcessorContext ctx = newCtx();
                String callId = "call_w3";
                ctx.getOrCreateToolCall(callId, "write");
                String path = "out/grow.md";

                String first = "a".repeat(300);
                DeltaWriteFlusher.maybeFlush(callId, "write",
                        Map.of("filePath", path, "content", first), "{}", ctx);

                String second = first + "b".repeat(300);
                DeltaWriteFlusher.maybeFlush(callId, "write",
                        Map.of("filePath", path, "content", second), "{}", ctx);

                Path target = tempDir.resolve(path);
                assertThat(Files.readString(target)).isEqualTo(second);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void maybeFlush_skippedWhenPathMissing() {
        InstanceContext.run(tempDir.toString(), () -> {
            try {
                ProcessorContext ctx = newCtx();
                String callId = "call_w4";
                ctx.getOrCreateToolCall(callId, "write");
                DeltaWriteFlusher.maybeFlush(callId, "write",
                        Map.of("content", "z".repeat(300)), "{}", ctx);
                assertThat(Files.list(tempDir).findAny()).isEmpty();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void maybeFlushBegin_createsEmptyFileAndRegistersSessionPath() {
        InstanceContext.run(tempDir.toString(), () -> {
            try {
                ProcessorContext ctx = newCtx();
                String callId = "call_wb1";
                ctx.getOrCreateToolCall(callId, "write_begin");
                Map<String, Object> input = Map.of("path", "out/early.md");
                DeltaWriteFlusher.maybeFlushBegin(callId, input, "{\"path\":\"out/early.md\"}", ctx);

                Path target = tempDir.resolve("out/early.md");
                assertThat(Files.exists(target)).isTrue();
                assertThat(Files.readString(target)).isEmpty();
                assertThat(WriteSessionState.pathFor("ses_flush")).isEqualTo("out/early.md");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void maybeFlush_writeContentUsesSessionPath() {
        InstanceContext.run(tempDir.toString(), () -> {
            try {
                ProcessorContext ctx = newCtx();
                WriteSessionState.set("ses_flush", "out/session.md", tempDir.resolve("out/session.md").toString());
                String callId = "call_wc1";
                ctx.getOrCreateToolCall(callId, "write_content");

                String content = "z".repeat(300);
                Map<String, Object> input = Map.of("content", content);
                DeltaWriteFlusher.maybeFlush(callId, "write_content", input, "{}", ctx);

                Path target = tempDir.resolve("out/session.md");
                assertThat(Files.exists(target)).isTrue();
                assertThat(Files.readString(target)).isEqualTo(content);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void clearSession_preservesWriteSessionStateAcrossSimulatedTurns() {
        WriteSessionState.set("ses_flush", "out/cross.md", "out/cross.md");
        DeltaWriteFlusher.clearSession("ses_flush");
        assertThat(WriteSessionState.pathFor("ses_flush")).isEqualTo("out/cross.md");
        WriteSessionState.clear("ses_flush");
    }

    @Test
    void maybeFlushBegin_deletesOrphanOnStreamingPathGrowth() {
        InstanceContext.run(tempDir.toString(), () -> {
            try {
                ProcessorContext ctx = newCtx();
                String callId = "call_wb_orphan";
                ctx.getOrCreateToolCall(callId, "write_begin");

                // 模拟流式 path 逐步补全：周 → 周朝历史 → 周朝历史文章 → 周朝历史文章.md
                String[] partials = {"周", "周朝历史", "周朝历史文章", "周朝历史文章.md"};
                for (String p : partials) {
                    DeltaWriteFlusher.maybeFlushBegin(callId, Map.of("path", p),
                            "{\"path\":\"" + p + "\"}", ctx);
                }

                assertThat(Files.exists(tempDir.resolve("周朝历史文章.md"))).isTrue();
                // 中间半截文件名应被清理
                assertThat(Files.exists(tempDir.resolve("周"))).isFalse();
                assertThat(Files.exists(tempDir.resolve("周朝历史"))).isFalse();
                assertThat(Files.exists(tempDir.resolve("周朝历史文章"))).isFalse();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    private static ProcessorContext newCtx() {
        MessageInfo info = new MessageInfo();
        info.setId("msg_flush");
        info.setSessionId("ses_flush");
        ChatMessage msg = ChatMessage.builder().info(info).build();
        return new ProcessorContext(msg, "ses_flush", "glm-5.1", "wxp-dashscope", GlobalBus.INSTANCE);
    }
}
