package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.DailySessionLogBuilder.DailyLogDraft;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DailySessionLogBuilderTest {

    @Test
    void build_includesTitleAndUserSnippets() {
        Session session = new Session();
        session.setId("ses_test_001");
        session.setTitle("记忆系统改造");
        session.setCreatedAt(1_700_000_000_000L);
        session.setUpdatedAt(1_700_000_100_000L);

        List<ChatMessage> messages = List.of(
                MessageCreate.createUserMessage("ses_test_001", "如何实现 DailyJob 摘要"),
                MessageCreate.createUserMessage("ses_test_001", "请对齐架构 HTML"));

        DailyLogDraft draft = DailySessionLogBuilder.build(session, messages, null, new MemoryConfig.DailyConfig());

        assertThat(draft.content()).startsWith("## 会话日志").contains("记忆系统改造").contains("ses_test_001");
        assertThat(draft.content()).contains("### 要点");
        assertThat(draft.content()).contains("如何实现 DailyJob 摘要");
        assertThat(draft.content()).doesNotMatch("(?s).*archived at\\s+\\d{13}.*");
        assertThat(draft.description()).isNotBlank();
        assertThat(draft.description().length()).isLessThanOrEqualTo(150);
        assertThat(draft.messageFingerprint()).isNotBlank();
    }

    @Test
    void build_referencesExtractorPreview() {
        Session session = new Session();
        session.setId("ses_ext");
        session.setTitle("t");
        session.setCreatedAt(1L);
        session.setUpdatedAt(2L);

        Memory extractor = new Memory();
        extractor.setContent("用户偏好使用 PostgreSQL 存储记忆，并开启 hybrid search。");

        DailyLogDraft draft = DailySessionLogBuilder.build(session, List.of(), extractor, new MemoryConfig.DailyConfig());

        assertThat(draft.content()).contains("### 关联");
        assertThat(draft.content()).contains("`memory/extracted/ses_ext/summary`");
        assertThat(draft.content()).contains("PostgreSQL");
    }

    @Test
    void build_usesCompactionSummaryWhenPresent() {
        Session session = new Session();
        session.setId("ses_compact");
        session.setTitle("压缩会话");
        session.setCreatedAt(1L);
        session.setUpdatedAt(2L);

        ChatMessage compactMsg = MessageCreate.createAssistantMessage("ses_compact", "glm", "p");
        compactMsg.getParts().add(
                com.winning.ihs.agentrt.base.model.MessagePart.builder()
                        .type(com.winning.ihs.agentrt.msg.core.MsgPartType.TEXT)
                        .id("p1").sessionID("ses_compact").messageID(compactMsg.getInfo().getId())
                        .text("[Compaction Summary]\n\nPrevious conversation covered:\n- 3 user messages\n")
                        .build());

        DailyLogDraft draft = DailySessionLogBuilder.build(session, List.of(compactMsg), null, new MemoryConfig.DailyConfig());

        assertThat(draft.content()).contains("[Compaction Summary]");
    }

    @Test
    void shouldSkipUnchanged_whenFingerprintMatches() {
        Memory existing = new Memory();
        existing.setContentHash("abc123");

        assertThat(DailySessionLogBuilder.shouldSkipUnchanged(existing, "abc123", true)).isTrue();
        assertThat(DailySessionLogBuilder.shouldSkipUnchanged(existing, "other", true)).isFalse();
        assertThat(DailySessionLogBuilder.shouldSkipUnchanged(existing, "abc123", false)).isFalse();
    }

    @Test
    void fingerprint_changesWhenMessagesChange() {
        String fp1 = DailySessionLogBuilder.computeFingerprint("s1", 2, 2, 100L,
                List.of("a"), null, null);
        String fp2 = DailySessionLogBuilder.computeFingerprint("s1", 3, 2, 200L,
                List.of("a"), null, null);
        assertThat(fp1).isNotEqualTo(fp2);
    }
}
