package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 压缩质量校验器 — 对压缩结果进行四项质量校验。
 */
public class CompactQualityChecker {

    private static final Set<String> STOP_WORDS = buildStopWords();

    /** 默认尾部保护条数（与 AutoCompactConfig.tailProtection 默认值一致） */
    private static final int DEFAULT_TAIL_PROTECTION = 20;

    public QualityCheckResult check(List<ChatMessage> originalMessages,
                                    List<ChatMessage> compactedMessages,
                                    CompactionConfig.QualityConfig config,
                                    int modelTokenLimit,
                                    int autoCompactBuffer) {
        return check(originalMessages, compactedMessages, config,
                modelTokenLimit, autoCompactBuffer, DEFAULT_TAIL_PROTECTION);
    }

    /**
     * 质量校验 — tailProtection 须与 L4 实际使用的配置值一致，否则尾部校验口径错位。
     */
    public QualityCheckResult check(List<ChatMessage> originalMessages,
                                    List<ChatMessage> compactedMessages,
                                    CompactionConfig.QualityConfig config,
                                    int modelTokenLimit,
                                    int autoCompactBuffer,
                                    int tailProtection) {
        if (originalMessages == null) { originalMessages = new ArrayList<>(); }
        if (compactedMessages == null) { compactedMessages = new ArrayList<>(); }
        if (config == null) { config = new CompactionConfig.QualityConfig(); }
        if (tailProtection <= 0) { tailProtection = DEFAULT_TAIL_PROTECTION; }

        List<String> failures = new ArrayList<>();

        boolean integrityPassed = checkIntegrity(compactedMessages, failures);
        boolean tailProtectionPassed = checkTailProtection(originalMessages, compactedMessages, tailProtection, failures);

        Set<String> keywords = extractKeywords(originalMessages);
        String compactedText = extractAllText(compactedMessages);
        double coverageRatio = calculateKeywordCoverage(keywords, compactedText);
        double requiredRatio = config.getKeywordCoverageRatio();
        boolean coveragePassed = coverageRatio >= requiredRatio;
        if (!coveragePassed) { failures.add("关键词覆盖率 " + String.format("%.2f", coverageRatio * 100) + "% < 阈值 " + String.format("%.2f", requiredRatio * 100) + "%"); }

        int estimatedTokens = L0TokenEstimatorV2.estimateTokens(compactedMessages);
        int threshold = modelTokenLimit - autoCompactBuffer;
        boolean tokenBudgetPassed = estimatedTokens <= threshold;
        if (!tokenBudgetPassed) { failures.add("压缩后 token " + estimatedTokens + " > 预算阈值 " + threshold); }

        boolean passed = integrityPassed && tailProtectionPassed && coveragePassed && tokenBudgetPassed;
        int originalCount = originalMessages.size();
        int compactedCount = compactedMessages.size();

        return new QualityCheckResult(passed, integrityPassed, tailProtectionPassed,
                coveragePassed, tokenBudgetPassed, coverageRatio,
                originalCount, compactedCount, estimatedTokens, threshold);
    }

    private boolean checkIntegrity(List<ChatMessage> compactedMessages, List<String> failures) {
        if (compactedMessages.isEmpty()) { failures.add("压缩后消息列表为空"); return false; }
        ChatMessage firstMsg = compactedMessages.get(0);
        boolean hasSummary = false;
        if (firstMsg.getParts() != null) {
            for (MessagePart part : firstMsg.getParts()) {
                if (part.getType() == MsgPartType.COMPACT) { hasSummary = true; break; }
                if (part.getType() == MsgPartType.TEXT && part.getText() != null) {
                    String text = part.getText().toLowerCase();
                    if (text.contains("[compact summary]") || text.contains("[摘要]") || text.contains("compact summary")) { hasSummary = true; break; }
                }
            }
        }
        if (!hasSummary) { failures.add("首条消息不是摘要消息"); return false; }
        return true;
    }

    private boolean checkTailProtection(List<ChatMessage> originalMessages,
                                         List<ChatMessage> compactedMessages,
                                         int tailProtection, List<String> failures) {
        if (originalMessages.isEmpty() || compactedMessages.isEmpty()) { return true; }
        int tailStart = Math.max(0, originalMessages.size() - tailProtection);
        int expectedTailCount = originalMessages.size() - tailStart;
        int compactedTailStart = Math.max(0, compactedMessages.size() - expectedTailCount);
        if (compactedMessages.size() < expectedTailCount) { failures.add("尾部保护不足"); return false; }
        int mismatchCount = 0;
        for (int i = 0; i < expectedTailCount; i++) {
            String originalText = extractTextFromMessage(originalMessages.get(tailStart + i));
            String compactedText = extractTextFromMessage(compactedMessages.get(compactedTailStart + i));
            if (!originalText.equals(compactedText)) { mismatchCount++; }
        }
        if (mismatchCount > 0) { failures.add("尾部保护校验: " + mismatchCount + "/" + expectedTailCount + " 条不匹配"); return false; }
        return true;
    }

    private double calculateKeywordCoverage(Set<String> keywords, String compactedText) {
        if (keywords == null || keywords.isEmpty()) { return 1.0; }
        if (compactedText == null || compactedText.isEmpty()) { return 0.0; }
        String lowerCompacted = compactedText.toLowerCase();
        int matched = 0;
        for (String keyword : keywords) { if (lowerCompacted.contains(keyword.toLowerCase())) { matched++; } }
        return (double) matched / keywords.size();
    }

    private Set<String> extractKeywords(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) { return new HashSet<>(); }
        Map<String, Integer> wordFreq = new HashMap<>();
        String allText = extractAllText(messages);
        String[] tokens = allText.split("[^a-zA-Z0-9]+");
        for (String token : tokens) {
            String lower = token.toLowerCase();
            if (lower.length() > 2 && !STOP_WORDS.contains(lower)) { wordFreq.merge(lower, 1, Integer::sum); }
        }
        List<String> chineseSegments = extractChineseSegments(allText);
        for (String segment : chineseSegments) {
            for (int windowSize = 2; windowSize <= Math.min(4, segment.length()); windowSize++) {
                for (int start = 0; start <= segment.length() - windowSize; start++) {
                    String fragment = segment.substring(start, start + windowSize);
                    if (!STOP_WORDS.contains(fragment)) { wordFreq.merge(fragment, 1, Integer::sum); }
                }
            }
        }
        Set<String> keywords = new HashSet<>();
        for (Map.Entry<String, Integer> entry : wordFreq.entrySet()) { if (entry.getValue() >= 2) { keywords.add(entry.getKey()); } }
        return keywords;
    }

    private List<String> extractChineseSegments(String text) {
        if (text == null || text.isEmpty()) { return new ArrayList<>(); }
        List<String> segments = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (L0TokenEstimatorV2.isChineseChar(c)) { current.append(c); }
            else { if (current.length() >= 2) { segments.add(current.toString()); } current = new StringBuilder(); }
        }
        if (current.length() >= 2) { segments.add(current.toString()); }
        return segments;
    }

    private String extractAllText(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) { return ""; }
        StringBuilder sb = new StringBuilder();
        for (ChatMessage msg : messages) {
            if (msg.getParts() != null) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getText() != null && !part.getText().isEmpty()) { sb.append(part.getText()).append(" "); }
                    if (part.getType() == MsgPartType.TOOL && part.getState() != null && part.getState().getOutput() != null) { sb.append(part.getState().getOutput()).append(" "); }
                    if (part.getType() == MsgPartType.REASONING && part.getReasoning() != null) { sb.append(part.getReasoning()).append(" "); }
                }
            }
        }
        return sb.toString();
    }

    private String extractTextFromMessage(ChatMessage msg) {
        if (msg == null || msg.getParts() == null) { return ""; }
        StringBuilder sb = new StringBuilder();
        for (MessagePart part : msg.getParts()) { if (part.getText() != null) { sb.append(part.getText()); } }
        return sb.toString();
    }

    private static Set<String> buildStopWords() {
        Set<String> words = new HashSet<>();
        words.addAll(List.of("the", "and", "or", "not", "but", "in", "on", "at", "to", "for", "of", "with", "by", "from", "is", "was", "are", "were", "be", "been", "have", "has", "had", "do", "does", "did", "will", "would", "can", "could", "should", "may", "might", "must", "shall", "a", "an", "this", "that", "these", "those", "it", "its", "he", "she", "they", "we", "you", "me", "my", "your", "our", "his", "her", "their", "what", "which", "who", "whom", "where", "when", "how", "why", "all", "each", "every", "both", "any", "few", "more", "most", "other", "some", "such", "no", "only", "same", "so", "than", "too", "very", "just", "also", "then", "now", "here", "there"));
        words.addAll(List.of("的", "了", "在", "是", "我", "有", "和", "就", "不", "人", "都", "一", "一个", "上", "也", "很", "到", "说", "要", "去", "你", "会", "着", "没有", "看", "好", "自己", "这", "他", "她", "它", "们", "那", "什么", "怎么", "为什么", "因为", "所以", "但是", "而且", "如果", "虽然", "然后", "可以", "应该", "可能", "需要"));
        return words;
    }
}