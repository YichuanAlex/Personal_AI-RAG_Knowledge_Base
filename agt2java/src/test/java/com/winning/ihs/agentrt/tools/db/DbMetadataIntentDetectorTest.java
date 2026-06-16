package com.winning.ihs.agentrt.tools.db;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DbMetadataIntentDetectorTest {

    @Test
    void detectsTableCountQuestion() {
        assertThat(DbMetadataIntentDetector.detect("你有多少张表")).isEqualTo(DbMetadataIntent.TABLE_COUNT);
        assertThat(DbMetadataIntentDetector.detect("how many tables in primary")).isEqualTo(DbMetadataIntent.TABLE_COUNT);
    }

    @Test
    void detectsDomainListQuestion() {
        assertThat(DbMetadataIntentDetector.detect("有哪些域")).isEqualTo(DbMetadataIntent.DOMAIN_LIST);
        assertThat(DbMetadataIntentDetector.detect("list domains for datasource")).isEqualTo(DbMetadataIntent.DOMAIN_LIST);
    }

    @Test
    void ignoresConversationalMessages() {
        assertThat(DbMetadataIntentDetector.detect("你好")).isNull();
        assertThat(DbMetadataIntentDetector.detect("ok")).isNull();
    }

    @Test
    void ignoresUnrelatedQuestions() {
        assertThat(DbMetadataIntentDetector.detect("查一下卫宁健康股价")).isNull();
    }
}
