package com.winning.ihs.agentrt.rag.answer;

import java.util.ArrayList;
import java.util.List;

public record EvidencePacket(
        String query,
        QueryPlan plan,
        List<NumberedSource> numberedSources,
        EvidenceGrade evidenceGrade,
        double totalEvidenceScore
) {
    // EVIDENCE_GRADE_THRESHOLDS:
    // HIGH: 平均分数 >= 0.8 且至少 2 个证据来源
    private static final double HIGH_AVG_THRESHOLD = 0.8;
    // MEDIUM: 平均分数 >= 0.5 且至少 1 个证据来源
    private static final double MEDIUM_AVG_THRESHOLD = 0.5;
    // LOW: 低于 MEDIUM 阈值或证据列表为空

    public static EvidencePacket of(QueryPlan plan, List<EvidenceSpan> evidence) {
        double totalScore = evidence.stream().mapToDouble(EvidenceSpan::score).sum();
        EvidenceGrade grade = deriveGrade(evidence, totalScore);
        List<NumberedSource> sources = new ArrayList<>();
        for (int i = 0; i < evidence.size(); i++) {
            EvidenceSpan es = evidence.get(i);
            sources.add(new NumberedSource(i + 1, es.docId(), es.pageNo(), es.headingPath(), es.text()));
        }
        return new EvidencePacket(plan.query(), plan, List.copyOf(sources), grade, totalScore);
    }

    static EvidenceGrade deriveGrade(List<EvidenceSpan> evidence, double totalScore) {
        if (evidence.isEmpty()) return EvidenceGrade.LOW;
        double avg = totalScore / evidence.size();
        if (evidence.size() >= 2 && avg >= HIGH_AVG_THRESHOLD) return EvidenceGrade.HIGH;
        if (evidence.size() >= 1 && avg >= MEDIUM_AVG_THRESHOLD) return EvidenceGrade.MEDIUM;
        return EvidenceGrade.LOW;
    }
}