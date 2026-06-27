package com.winning.ihs.agentrt.core.memory;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryExtractSupportTest {

    @Test
    void normalizeJournalContent_replacesHallucinatedDate() {
        LocalDate today = LocalDate.of(2026, 6, 25);
        String normalized = MemoryExtractSupport.normalizeJournalContent(
                "2024-05-24：发现定时任务名称不符", today);
        assertThat(normalized).isEqualTo("2026-06-25：发现定时任务名称不符");
    }

    @Test
    void normalizeJournalContent_keepsBodyWhenNoLeadingDate() {
        LocalDate today = LocalDate.of(2026, 6, 25);
        String normalized = MemoryExtractSupport.normalizeJournalContent("发现定时任务名称不符", today);
        assertThat(normalized).isEqualTo("2026-06-25：发现定时任务名称不符");
    }

    @Test
    void sourceSessionIdFromMetadata_parsesJson() {
        String metadata = "{\"sourceSessionId\":\"ses_abc123\",\"date\":\"2026-06-25\"}";
        assertThat(MemoryExtractSupport.sourceSessionIdFromMetadata(metadata)).isEqualTo("ses_abc123");
    }

    @Test
    void buildMetadata_formatsExpectedFields() {
        assertThat(MemoryExtractSupport.buildMetadata("ses_x", LocalDate.of(2026, 6, 25)))
                .isEqualTo("{\"sourceSessionId\":\"ses_x\",\"date\":\"2026-06-25\"}");
    }
}
