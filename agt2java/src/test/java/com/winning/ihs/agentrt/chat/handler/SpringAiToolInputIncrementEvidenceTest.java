package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.app.main.AgentRTApplication;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.part.ToolState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import com.winning.ihs.agentrt.testsupport.LlmApiTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

/**
    * 实证测试：观测 Spring AI 工具调用在本链路中的“参数增量”行为
    * 方法：
    * 1) 通过 Spy 拦截 GlobalBus.broadcast("message.part.updated", ...)
    * 2) 过滤 write 工具 part，记录 status/raw/content 长度轨迹
    * 3) 重点检查 pending 阶段是否出现多次 raw/content 增长（即 tool-input-delta 可见）
    * 说明：
    * - 这是“实证型”测试，依赖本地可用模型与网络（ActiveProfiles=local）
    * - 该测试用于回答“底层是否真的提供了可见工具参数增量”，而非验证业务正确性
 */
@SpringBootTest(classes = AgentRTApplication.class)
@ActiveProfiles("local")
class SpringAiToolInputIncrementEvidenceTest {

    @Autowired
    private SessionService sessionService;

    @Autowired
    private PromptService promptService;

    @SpyBean
    private GlobalBus globalBus;

    private record WritePartEvent(
            long tsNanos,
            String callId,
            String status,
            int rawLen,
            int contentLen
    ) {}

    @Test
    void shouldProvideEvidenceForToolInputDeltaVisibility() {
        LlmApiTestSupport.assumeLlmApiKeyPresent();
        List<WritePartEvent> observed = new CopyOnWriteArrayList<>();
        GlobalBus.INSTANCE = globalBus;
        doAnswer(invocation -> {
            String eventType = invocation.getArgument(0, String.class);
            Object data = invocation.getArgument(1);
            if ("message.part.updated".equals(eventType) && data instanceof Map<?, ?> payload) {
                Object propertiesObj = payload.get("properties");
                if (propertiesObj instanceof Map<?, ?> properties
                        && properties.get("part") instanceof MessagePart part
                        && "write".equals(part.getTool())) {
                    ToolState state = part.getState();
                    String status = state != null && state.getStatus() != null
                            ? state.getStatus().name().toLowerCase()
                            : "unknown";
                    int rawLen = state != null && state.getRaw() != null ? state.getRaw().length() : 0;
                    int contentLen = 0;
                    if (state != null && state.getInput() != null && state.getInput().get("content") != null) {
                        contentLen = String.valueOf(state.getInput().get("content")).length();
                    }
                    observed.add(new WritePartEvent(
                            System.nanoTime(),
                            part.getCallID(),
                            status,
                            rawLen,
                            contentLen
                    ));
                }
            }
            return invocation.callRealMethod();
        }).when(globalBus).broadcast(anyString(), any());

        String sessionId = null;
        try {
            Session session = sessionService.create(
                    "test_user",
                    "test_project",
                    "/Users/admin/Documents/agentrt/ihsmdt/mdt-agt",
                    "spring-ai-tool-input-evidence"
            );
            sessionId = session.getId();

            ChatMessage response = promptService.prompt(
                    sessionId,
                    "请只调用 write 工具创建 stream-check.md，写入一篇 1200 字以上、至少 5 个章节的 Markdown 文章，直接写，不要搜索。",
                    "build",
                    null
            );
            assertThat(response).isNotNull();

            assertThat(observed)
                    .as("应该至少捕获到一个 write 的 message.part.updated 事件")
                    .isNotEmpty();

            Map<String, List<WritePartEvent>> byCall = new HashMap<>();
            for (WritePartEvent e : observed) {
                byCall.computeIfAbsent(e.callId(), k -> new ArrayList<>()).add(e);
            }
            assertThat(byCall).as("应至少存在一个 write callId").isNotEmpty();

            for (Map.Entry<String, List<WritePartEvent>> entry : byCall.entrySet()) {
                List<WritePartEvent> seq = entry.getValue().stream()
                        .sorted(Comparator.comparingLong(WritePartEvent::tsNanos))
                        .toList();

                List<WritePartEvent> pending = seq.stream()
                        .filter(e -> "pending".equals(e.status()))
                        .toList();
                List<WritePartEvent> running = seq.stream()
                        .filter(e -> "running".equals(e.status()))
                        .toList();

                LinkedHashSet<Integer> pendingRawLens = new LinkedHashSet<>();
                LinkedHashSet<Integer> pendingContentLens = new LinkedHashSet<>();
                for (WritePartEvent e : pending) {
                    pendingRawLens.add(e.rawLen());
                    pendingContentLens.add(e.contentLen());
                }

                System.out.println("[EVIDENCE] write.callId=" + entry.getKey());
                System.out.println("[EVIDENCE] totalEvents=" + seq.size()
                        + ", pendingEvents=" + pending.size()
                        + ", runningEvents=" + running.size());
                System.out.println("[EVIDENCE] pending.rawLens=" + pendingRawLens);
                System.out.println("[EVIDENCE] pending.contentLens=" + pendingContentLens);
                System.out.println("[EVIDENCE] first10="
                        + seq.stream().limit(10).map(e ->
                        e.status() + "(raw=" + e.rawLen() + ",content=" + e.contentLen() + ")").toList());

                // 核心断言（实证结论）：
                // 在当前 Spring AI + provider 组合下，pending 阶段几乎不出现可见的多次增量变化
                // 若将来底层真的开始稳定发 tool-input-delta，这个断言会失败，提醒我们更新结论
                assertThat(pendingRawLens.size())
                        .as("pending 阶段 raw 长度应为单态（当前链路无稳定可见 tool-input 增量）")
                        .isLessThanOrEqualTo(1);
                assertThat(pendingContentLens.size())
                        .as("pending 阶段 content 长度应为单态（当前链路无稳定可见 tool-input 增量）")
                        .isLessThanOrEqualTo(1);
            }
        } finally {
            if (sessionId != null) {
                try {
                    sessionService.delete(sessionId);
                } catch (Exception ignore) {
                    // ignore cleanup failure
                }
            }
        }
    }
}

