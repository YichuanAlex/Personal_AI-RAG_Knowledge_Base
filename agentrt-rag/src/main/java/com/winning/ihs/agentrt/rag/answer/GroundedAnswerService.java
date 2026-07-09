package com.winning.ihs.agentrt.rag.answer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class GroundedAnswerService {

    private static final Logger log = LoggerFactory.getLogger(GroundedAnswerService.class);

    // ABSTAIN_RULE: totalEvidenceScore < 0.3 或 evidenceGrade == LOW 或 无来源 → abstained=true
    private static final double ABSTAIN_SCORE_THRESHOLD = 0.3;

    private static final String ABSTAIN_MESSAGE = "检索证据不足，无法可靠回答";

    private static final String SYSTEM_PROMPT =
            "你是一个忠实于检索结果的问答助手。你的回答必须严格执行以下规则：\n"
                    + "1. 只使用下方 numberedSources 中的信息，禁止使用任何外部知识或内部记忆。\n"
                    + "2. 每个句子只陈述一个事实。\n"
                    + "3. 每个句子的末尾用 [n] 标注该句信息的来源编号，n 必须对应 numberedSources 中的索引。\n"
                    + "4. 如果多个来源支持同一事实，用 [n][m] 标注。\n"
                    + "5. 如果 numberedSources 中的信息不足以回答用户问题，必须回答\"检索证据不足，无法可靠回答\"，不要编造。\n"
                    + "6. 使用中文回答。";

    private final ChatClient.Builder chatClientBuilder;

    public GroundedAnswerService(ChatClient.Builder chatClientBuilder) {
        this.chatClientBuilder = chatClientBuilder;
    }

    public GroundedAnswer answer(EvidencePacket packet) {
        if (shouldAbstain(packet)) {
            log.info("GroundedAnswer aborted: grade={} totalScore={} sources={}",
                    packet.evidenceGrade(), packet.totalEvidenceScore(), packet.numberedSources().size());
            return new GroundedAnswer(null, List.of(), true, ABSTAIN_MESSAGE, 0.0);
        }

        if (chatClientBuilder == null) {
            log.debug("ChatClient unavailable, using rule-based fallback");
            return ruleBasedAnswer(packet);
        }

        try {
            return llmAnswer(packet);
        } catch (Exception e) {
            log.warn("LLM answer failed, falling back to rule-based: {}", e.getMessage());
            return ruleBasedAnswer(packet);
        }
    }

    private boolean shouldAbstain(EvidencePacket packet) {
        return packet.evidenceGrade() == EvidenceGrade.LOW
                || packet.totalEvidenceScore() < ABSTAIN_SCORE_THRESHOLD
                || packet.numberedSources().isEmpty();
    }

    private GroundedAnswer llmAnswer(EvidencePacket packet) {
        String numberedSourcesStr = packet.numberedSources().stream()
                .map(s -> "[%d] %s".formatted(s.index(), s.text()))
                .collect(Collectors.joining("\n"));

        String userPrompt = "numberedSources:\n" + numberedSourcesStr
                + "\n\n用户问题：" + packet.query();

        ChatClient client = chatClientBuilder.build();

        String result;
        try {
            result = client.prompt()
                    .system(SYSTEM_PROMPT)
                    .user(userPrompt)
                    .call()
                    .content();
        } catch (Exception e) {
            log.warn("LLM call failed: {}", e.getMessage());
            return ruleBasedAnswer(packet);
        }

        if (result == null || result.isBlank()) {
            log.warn("LLM returned empty response");
            return ruleBasedAnswer(packet);
        }

        if (result.contains("检索证据不足")) {
            return new GroundedAnswer(null, List.of(), true, "检索证据不足，无法可靠回答", 0.0);
        }

        List<Citation> citations = packet.numberedSources().stream()
                .map(s -> new Citation(s.index(), s.docId(), s.pageNo(), s.headingPath()))
                .toList();

        return new GroundedAnswer(result, citations, false, null, computeConfidence(packet));
    }

    GroundedAnswer ruleBasedAnswer(EvidencePacket packet) {
        List<NumberedSource> sources = packet.numberedSources();
        if (sources.isEmpty()) {
            return new GroundedAnswer(null, List.of(), true, ABSTAIN_MESSAGE, 0.0);
        }

        StringBuilder sb = new StringBuilder();
        List<Citation> used = new ArrayList<>();
        for (NumberedSource s : sources) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(s.text()).append(" [").append(s.index()).append("]");
            used.add(new Citation(s.index(), s.docId(), s.pageNo(), s.headingPath()));
        }

        return new GroundedAnswer(sb.toString(), List.copyOf(used), false, null, computeConfidence(packet));
    }

    private double computeConfidence(EvidencePacket packet) {
        int n = packet.numberedSources().size();
        if (n == 0) return 0.0;
        return switch (packet.evidenceGrade()) {
            case HIGH -> Math.min(1.0, packet.totalEvidenceScore() / n + 0.2);
            case MEDIUM -> Math.min(0.7, packet.totalEvidenceScore() / n);
            case LOW -> 0.0;
        };
    }
}