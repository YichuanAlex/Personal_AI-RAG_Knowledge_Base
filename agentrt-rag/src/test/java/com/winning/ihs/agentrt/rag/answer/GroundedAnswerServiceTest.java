package com.winning.ihs.agentrt.rag.answer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroundedAnswerServiceTest {

    private final GroundedAnswerService service = new GroundedAnswerService(null);

    private static QueryPlan plan(String query) {
        return new QueryPlan(query, List.of(), List.of("doc-1"));
    }

    @Test
    void sufficientEvidenceShouldProduceAnswerWithCitations() {
        var evidence = List.of(
                new EvidenceSpan("doc-1", 3, "> 治疗 > 用药", "二甲双胍是2型糖尿病首选口服药", 0.9),
                new EvidenceSpan("doc-1", 4, "> 治疗 > 剂量", "成人起始剂量为每次500mg每日两次", 0.85)
        );
        var plan = plan("二甲双胍用法用量");
        var packet = EvidencePacket.of(plan, evidence);

        var result = service.answer(packet);

        assertThat(result.abstained()).isFalse();
        assertThat(result.answer()).isNotNull();
        assertThat(result.answer()).contains("[1]");
        assertThat(result.answer()).contains("[2]");
        assertThat(result.citations()).hasSize(2);
        assertThat(result.citations().get(0).sourceIndex()).isEqualTo(1);
        assertThat(result.citations().get(0).docId()).isEqualTo("doc-1");
        assertThat(result.citations().get(1).sourceIndex()).isEqualTo(2);
    }

    @Test
    void citationsShouldMapBackToNumberedSources() {
        var evidence = List.of(
                new EvidenceSpan("doc-1", 3, "> 治疗 > 用药", "二甲双胍是2型糖尿病首选口服药", 0.9),
                new EvidenceSpan("doc-1", 4, "> 治疗 > 剂量", "成人起始剂量为每次500mg每日两次", 0.85)
        );
        var plan = plan("二甲双胍用法用量");
        var packet = EvidencePacket.of(plan, evidence);

        var result = service.answer(packet);

        for (Citation c : result.citations()) {
            NumberedSource matched = packet.numberedSources().stream()
                    .filter(s -> s.index() == c.sourceIndex())
                    .findFirst()
                    .orElse(null);
            assertThat(matched).isNotNull();
            assertThat(matched.docId()).isEqualTo(c.docId());
            assertThat(matched.pageNo()).isEqualTo(c.pageNo());
            assertThat(matched.headingPath()).isEqualTo(c.headingPath());
        }
    }

    @Test
    void abstainWhenEvidenceGradeIsLow() {
        var evidence = List.of(
                new EvidenceSpan("doc-2", 1, "", "提及极少的内容", 0.2)
        );
        var plan = plan("罕见病治疗");
        var packet = EvidencePacket.of(plan, evidence);

        var result = service.answer(packet);

        assertThat(result.abstained()).isTrue();
        assertThat(result.answer()).isNull();
        assertThat(result.abstainReason()).contains("证据不足");
    }

    @Test
    void abstainWithReasonWhenTotalScoreBelowThreshold() {
        var evidence = List.of(
                new EvidenceSpan("doc-1", 1, "", "低分片段", 0.2),
                new EvidenceSpan("doc-1", 2, "", "另一个低分片段", 0.05)
        );
        var plan = plan("测试问题");
        var packet = EvidencePacket.of(plan, evidence);

        var result = service.answer(packet);

        assertThat(result.abstained()).isTrue();
        assertThat(result.answer()).isNull();
        assertThat(result.abstainReason()).isNotBlank();
    }

    @Test
    void abstainWhenNoSources() {
        var plan = plan("不存在的问题");
        var packet = EvidencePacket.of(plan, List.of());

        var result = service.answer(packet);

        assertThat(result.abstained()).isTrue();
        assertThat(result.answer()).isNull();
    }

    @Test
    void ruleBasedAnswerShouldIncludeAllSourceTextWithIndex() {
        var evidence = List.of(
                new EvidenceSpan("doc-1", 3, "> 章节A", "片段一的内容", 0.9),
                new EvidenceSpan("doc-1", 5, "> 章节B", "片段二的内容", 0.8)
        );
        var plan = plan("规则降级测试");
        var packet = EvidencePacket.of(plan, evidence);

        var result = service.answer(packet);

        assertThat(result.abstained()).isFalse();
        assertThat(result.answer()).contains("[1]");
        assertThat(result.answer()).contains("[2]");
        assertThat(result.answer()).contains("片段一的内容");
        assertThat(result.answer()).contains("片段二的内容");
    }

    @Test
    void ruleBasedFallbackWhenChatClientNullShouldNotThrow() {
        var evidence = List.of(
                new EvidenceSpan("doc-1", 1, "", "测试内容", 0.95)
        );
        var plan = plan("测试");
        var packet = EvidencePacket.of(plan, evidence);

        GroundedAnswerService svc = new GroundedAnswerService(null);
        var result = svc.answer(packet);

        assertThat(result.abstained()).isFalse();
        assertThat(result.answer()).isNotNull();
    }

    @Test
    void chatClientNotAvailableDoesNotBlock() {
        GroundedAnswerService svc = new GroundedAnswerService(null);
        var evidence = List.of(
                new EvidenceSpan("doc-1", 1, "", "内容A", 0.7),
                new EvidenceSpan("doc-1", 2, "", "内容B", 0.6)
        );
        var packet = EvidencePacket.of(plan("测试"), evidence);

        var result = svc.answer(packet);

        assertThat(result.abstained()).isFalse();
        assertThat(result.answer()).isNotNull();
        assertThat(result.citations()).hasSize(2);
    }
}