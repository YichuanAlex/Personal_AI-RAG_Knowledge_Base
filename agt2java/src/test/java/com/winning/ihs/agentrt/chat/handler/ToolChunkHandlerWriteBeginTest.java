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
import org.springframework.ai.chat.messages.AssistantMessage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 证明 write_begin 的增量落盘只在工具参数完整（path 读全）时触发，
 * 流式过程中不会对半截 path 逐个创建空文件。
 */
class ToolChunkHandlerWriteBeginTest {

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
        DeltaWriteFlusher.clearSession("ses_wb");
        WriteSessionState.clear("ses_wb");
    }

    @Test
    void writeBeginFlushesOnlyWhenArgsComplete() {
        InstanceContext.run(tempDir.toString(), () -> {
            try {
                ProcessorContext ctx = newCtx();
                StringBuilder textAcc = new StringBuilder();
                AtomicBoolean textStarted = new AtomicBoolean(false);
                AtomicReference<com.winning.ihs.agentrt.base.model.MessagePart> textPart = new AtomicReference<>(null);

                String callId = "call_stream_wb";
                // 模拟流式逐步补全 path（累积模式）
                String[] cumulativeArgs = {
                        "{\"path\":\"周",
                        "{\"path\":\"周朝",
                        "{\"path\":\"周朝历史",
                        "{\"path\":\"周朝历史文章",
                        "{\"path\":\"周朝历史文章.md\"}"
                };
                for (String args : cumulativeArgs) {
                    AssistantMessage msg = AssistantMessage.builder()
                            .toolCalls(List.of(new AssistantMessage.ToolCall(callId, "function", "write_begin", args)))
                            .build();
                    ToolChunkHandler.handleChunk(msg, ctx, textAcc, textStarted, textPart, "ses_wb", "msg_wb");
                }

                // 只有最终文件存在，中间半截文件名不应被创建
                assertThat(Files.exists(tempDir.resolve("周朝历史文章.md"))).isTrue();
                assertThat(Files.exists(tempDir.resolve("周"))).isFalse();
                assertThat(Files.exists(tempDir.resolve("周朝"))).isFalse();
                assertThat(Files.exists(tempDir.resolve("周朝历史"))).isFalse();
                assertThat(Files.exists(tempDir.resolve("周朝历史文章"))).isFalse();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    private static ProcessorContext newCtx() {
        MessageInfo info = new MessageInfo();
        info.setId("msg_wb");
        info.setSessionId("ses_wb");
        ChatMessage msg = ChatMessage.builder().info(info).build();
        return new ProcessorContext(msg, "ses_wb", "glm-5.1", "wxp-dashaxe", GlobalBus.INSTANCE);
    }
}
