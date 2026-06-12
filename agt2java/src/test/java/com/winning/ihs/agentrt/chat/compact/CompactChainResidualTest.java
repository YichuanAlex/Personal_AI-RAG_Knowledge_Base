package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R2/R3 工具类与链式事实透传测试。
 */
class CompactChainResidualTest {

    private CompactionConfig config;

    @BeforeEach
    void setUp() {
        config = new CompactionConfig();
        config.getAutoCompact().setUseLlmSummary(false);
    }

    @Test
    void foldUserMessageIfNeeded_foldsGiantTextWithoutMutatingOriginal() {
        String giant = "U".repeat(20_000);
        ChatMessage original = buildUserMessage("msg_user", giant);

        ChatMessage folded = CompactFoldUtil.foldUserMessageIfNeeded(
                original, 5000, L5PtlEmergencyHandler.FOLD_KEEP_HEAD, L5PtlEmergencyHandler.FOLD_KEEP_TAIL);

        assertTrue(folded.getParts().get(0).getText().contains("[已折叠: 原文"));
        assertEquals(giant, original.getParts().get(0).getText(), "原始消息不可变");
        assertTrue(folded.getParts().get(0).getText().length() < giant.length());
    }

    @Test
    void pipeline_ensureUserMessagePreserved_foldsGiantUserOnRestore() {
        L5PtlEmergencyHandler emergencyHandler = new L5PtlEmergencyHandler();
        CompactionConfig tight = new CompactionConfig();
        tight.getEmergency().setKeepEmergency(1);
        tight.getEmergency().setFoldThresholdChars(5000);

        List<ChatMessage> messages = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            messages.add(buildUserMessage("msg_u" + i, "short " + i));
        }
        messages.add(buildUserMessage("msg_giant_user", "G".repeat(30_000)));

        CompactPipeline pipeline = new CompactPipeline(null, null, null, null,
                null, emergencyHandler, null, null, null);
        PipelineResult result = pipeline.execute(messages, tight, EntryPoint.PTL_ERROR, "glm-5.1", "sess_r2");

        boolean hasUser = result.getResultMessages().stream().anyMatch(CompactFoldUtil::isUserMessage);
        assertTrue(hasUser);
        ChatMessage lastUser = result.getResultMessages().stream()
                .filter(CompactFoldUtil::isUserMessage)
                .reduce((a, b) -> b)
                .orElseThrow();
        assertTrue(lastUser.getParts().get(0).getText().contains("[已折叠: 原文"));
        assertEquals("msg_giant_user", lastUser.getInfo().getId());
    }

    @Test
    void extractFactBlock_parsesZhAndEnSections() {
        String zh = "1. 关键事实 —\n- 端口 5433\n- 文件 StockGuard.java\n\n2. 摘要 —\n做了变更";
        assertTrue(CompactFactExtractor.extractFactBlock(zh).contains("5433"));

        String en = "1. Key Facts —\n- port 800\n\n2. Summary —\nI fixed it";
        assertTrue(CompactFactExtractor.extractFactBlock(en).contains("port 800"));
    }

    @Test
    void mergeWithCarriedFacts_deduplicatesAndPrependsHistory() {
        List<String> carried = List.of(
                "1. 关键事实 —\n- 端口 5433\n- 版本 v2.7.3",
                "1. 关键事实 —\n- 端口 5433\n- 阈值 250");
        String merged = CompactFactExtractor.mergeWithCarriedFacts(
                carried, "2. 摘要 —\n新变更", 4000);

        assertTrue(merged.contains("[历史关键事实]"));
        assertTrue(merged.contains("5433"));
        assertTrue(merged.contains("v2.7.3"));
        assertTrue(merged.contains("250"));
        assertTrue(merged.contains("新变更"));
        assertFalse(merged.indexOf("5433") > merged.lastIndexOf("5433"), "重复行应去重");
    }

    @Test
    void l4_skipsResummarizingCompactMessages_andCarriesFacts() {
        List<ChatMessage> captured = new ArrayList<>();
        L4LlmSummarizer mockSummarizer = new L4LlmSummarizer(msgs -> {
            captured.addAll(msgs);
            return "2. 摘要 —\n本轮新摘要";
        });
        L4AutoCompactHandler handler = new L4AutoCompactHandler(null, mockSummarizer);
        CompactionConfig llmConfig = new CompactionConfig();
        llmConfig.getAutoCompact().setUseLlmSummary(true);

        List<ChatMessage> messages = new ArrayList<>();
        messages.add(buildCompactMessage("1. 关键事实 —\n- 端口 5433\n- 版本 v2.7.3\n\n2. 摘要 —\n旧摘要"));
        for (int i = 0; i < 30; i++) {
            messages.add(buildUserMessage("msg_" + i, "对话 " + i));
        }

        List<ChatMessage> result = handler.execute(messages, llmConfig, "sess_r3");

        assertFalse(captured.stream().anyMatch(CompactFactExtractor::hasCompactPart),
                "COMPACT 消息不应送入 summarizer");
        String summaryText = result.get(0).getParts().get(0).getText();
        assertTrue(summaryText.contains("[历史关键事实]"));
        assertTrue(summaryText.contains("5433"));
        assertTrue(summaryText.contains("本轮新摘要"));
    }

    @Test
    void compactService_incrementsGenerationOnSave() throws Exception {
        CompactService service = new CompactService();
        String session = "sess_gen";
        try {
            CompactContext ctx1 = new CompactContext(
                    List.of(buildUserMessage("a", "1")), "a", 4, 10, 1L);
            service.save(session, ctx1);
            assertEquals(1, readGeneration(service, session));

            CompactContext ctx2 = new CompactContext(
                    List.of(buildUserMessage("b", "2")), "b", 4, 10, 2L);
            service.save(session, ctx2);
            assertEquals(2, readGeneration(service, session));
        } finally {
            service.clear(session);
        }
    }

    private static int readGeneration(CompactService service, String session) throws Exception {
        var field = CompactService.class.getDeclaredField("cache");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        var cache = (java.util.concurrent.ConcurrentHashMap<String, CompactContext>) field.get(service);
        CompactContext ctx = cache.get(session);
        return ctx != null ? ctx.getGeneration() : 0;
    }

    private ChatMessage buildUserMessage(String id, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.USER)
                .id(id).sessionId("sess_test")
                .createdAt(1000L).updatedAt(1000L).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part-" + id).sessionID("sess_test")
                .messageID(id).text(text).build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    private ChatMessage buildCompactMessage(String summaryText) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.SYSTEM)
                .id("compact_old").sessionId("sess_test")
                .createdAt(1000L).updatedAt(1000L).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.COMPACT)
                .id("part-compact").sessionID("sess_test")
                .messageID("compact_old").text(summaryText).synthetic(true).build();
        return new ChatMessage(info, List.of(part));
    }
}
