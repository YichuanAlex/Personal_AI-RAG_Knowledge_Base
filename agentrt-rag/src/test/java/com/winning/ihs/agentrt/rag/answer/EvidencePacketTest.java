package com.winning.ihs.agentrt.rag.answer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EvidencePacketTest {

    @Test
    void ofWithSufficientEvidenceShouldGradeHigh() {
        var plan = new QueryPlan("糖尿病用药", List.of("二甲双胍"), List.of("doc-1"));
        var evidence = List.of(
                new EvidenceSpan("doc-1", 3, "> 治疗 > 用药", "二甲双胍是首选", 0.9),
                new EvidenceSpan("doc-1", 4, "> 治疗 > 剂量", "起始剂量 500mg", 0.85)
        );

        var packet = EvidencePacket.of(plan, evidence);

        assertThat(packet.evidenceGrade()).isEqualTo(EvidenceGrade.HIGH);
        assertThat(packet.numberedSources()).hasSize(2);
        assertThat(packet.numberedSources().get(0).index()).isEqualTo(1);
        assertThat(packet.numberedSources().get(1).index()).isEqualTo(2);
        assertThat(packet.totalEvidenceScore()).isCloseTo(1.75, within(0.001));
    }

    @Test
    void ofWithSingleEvidenceShouldGradeMedium() {
        var plan = new QueryPlan("糖尿病用药", List.of(), List.of("doc-1"));
        var evidence = List.of(
                new EvidenceSpan("doc-1", 3, "> 治疗", "二甲双胍是首选口服药", 0.6)
        );

        var packet = EvidencePacket.of(plan, evidence);

        assertThat(packet.evidenceGrade()).isEqualTo(EvidenceGrade.MEDIUM);
        assertThat(packet.numberedSources()).hasSize(1);
        assertThat(packet.numberedSources().get(0).index()).isEqualTo(1);
    }

    @Test
    void ofWithLowScoreEvidenceShouldGradeMedium() {
        var plan = new QueryPlan("糖尿病用药", List.of(), List.of("doc-1"));
        var evidence = List.of(
                new EvidenceSpan("doc-1", 3, "> 治疗", "二甲双胍", 0.5)
        );

        var packet = EvidencePacket.of(plan, evidence);

        assertThat(packet.evidenceGrade()).isEqualTo(EvidenceGrade.MEDIUM);
    }

    @Test
    void ofWithEmptyEvidenceShouldGradeLow() {
        var plan = new QueryPlan("糖尿病用药", List.of(), List.of());
        var evidence = List.<EvidenceSpan>of();

        var packet = EvidencePacket.of(plan, evidence);

        assertThat(packet.evidenceGrade()).isEqualTo(EvidenceGrade.LOW);
        assertThat(packet.numberedSources()).isEmpty();
        assertThat(packet.totalEvidenceScore()).isEqualTo(0.0);
    }

    @Test
    void ofWithSingleLowScoreEvidenceShouldGradeLow() {
        var plan = new QueryPlan("罕见病", List.of(), List.of("doc-2"));
        var evidence = List.of(
                new EvidenceSpan("doc-2", 1, "", "提及极少", 0.2)
        );

        var packet = EvidencePacket.of(plan, evidence);

        assertThat(packet.evidenceGrade()).isEqualTo(EvidenceGrade.LOW);
        assertThat(packet.totalEvidenceScore()).isCloseTo(0.2, within(0.001));
    }

    @Test
    void deriveGradeShouldReturnHighWhenMultipleSourcesWithHighAvg() {
        var evidence = List.of(
                new EvidenceSpan("d1", 1, "", "a", 0.9),
                new EvidenceSpan("d1", 2, "", "b", 0.85)
        );
        assertThat(EvidencePacket.deriveGrade(evidence, 1.75)).isEqualTo(EvidenceGrade.HIGH);
    }

    @Test
    void deriveGradeShouldReturnMediumWhenSingleSource() {
        var evidence = List.of(
                new EvidenceSpan("d1", 1, "", "a", 0.6)
        );
        assertThat(EvidencePacket.deriveGrade(evidence, 0.6)).isEqualTo(EvidenceGrade.MEDIUM);
    }

    @Test
    void deriveGradeShouldReturnLowWhenScoreBelowMediumThreshold() {
        var evidence = List.of(
                new EvidenceSpan("d1", 1, "", "a", 0.3)
        );
        assertThat(EvidencePacket.deriveGrade(evidence, 0.3)).isEqualTo(EvidenceGrade.LOW);
    }

    @Test
    void deriveGradeShouldReturnLowWhenEmpty() {
        assertThat(EvidencePacket.deriveGrade(List.of(), 0.0)).isEqualTo(EvidenceGrade.LOW);
    }

    @Test
    void deriveGradeShouldReturnMediumWhenTwoSourcesButScoreBelowHigh() {
        var evidence = List.of(
                new EvidenceSpan("d1", 1, "", "a", 0.7),
                new EvidenceSpan("d1", 2, "", "b", 0.7)
        );
        assertThat(EvidencePacket.deriveGrade(evidence, 1.4)).isEqualTo(EvidenceGrade.MEDIUM);
    }

    private static org.assertj.core.data.Offset<Double> within(double value) {
        return org.assertj.core.data.Offset.offset(value);
    }
}