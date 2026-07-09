package com.winning.ihs.agentrt.rag.retrieve;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.winning.ihs.agentrt.rag.api.KnowledgePassage;

public class EvidenceSelector {

    private static final Pattern SENTENCE_SPLIT = Pattern.compile("[。！？；\\n\\r]+");

    public List<EvidenceSpan> select(String query, List<KnowledgePassage> passages, EvidenceOptions opts) {
        if (query == null || query.isBlank() || passages == null || passages.isEmpty()) return List.of();
        Set<String> qBigrams = bigrams(query);
        List<EvidenceSpan> all = new ArrayList<>();
        for (KnowledgePassage p : passages) {
            if (p.content() == null || p.content().isBlank()) continue;
            List<EvidenceSpan> spans = extractFromPassage(p, qBigrams);
            int kept = 0;
            for (EvidenceSpan span : spans) {
                if (span.score() < opts.minScore()) continue;
                all.add(span);
                kept++;
                if (kept >= opts.maxPerPassage()) break;
            }
        }
        all.sort(Comparator.comparingDouble(EvidenceSpan::score).reversed());
        if (all.size() > opts.topK()) all = all.subList(0, opts.topK());
        return all;
    }

    private List<EvidenceSpan> extractFromPassage(KnowledgePassage p, Set<String> qBigrams) {
        String content = p.content();
        List<EvidenceSpan> spans = new ArrayList<>();
        Matcher matcher = SENTENCE_SPLIT.matcher(content);
        int cursor = 0;
        while (matcher.find()) {
            String sentence = content.substring(cursor, matcher.start()).trim();
            if (!sentence.isEmpty()) {
                spans.add(buildSpan(p, qBigrams, sentence, cursor, matcher.start()));
            }
            cursor = matcher.end();
        }
        if (cursor < content.length()) {
            String sentence = content.substring(cursor).trim();
            if (!sentence.isEmpty()) {
                spans.add(buildSpan(p, qBigrams, sentence, cursor, content.length()));
            }
        }
        spans.sort(Comparator.comparingDouble(EvidenceSpan::score).reversed());
        return spans;
    }

    private EvidenceSpan buildSpan(KnowledgePassage p, Set<String> qBigrams, String sentence, int start, int end) {
        double score = score(qBigrams, sentence);
        int pageNo = parsePageNo(p.metadata());
        String headingPath = p.metadata() != null ? p.metadata().getOrDefault("headingPath", "") : "";
        return new EvidenceSpan(p.id(), p.docId(), pageNo, headingPath, sentence, score, start, end);
    }

    static double score(Set<String> qBigrams, String sentence) {
        if (qBigrams.isEmpty() || sentence.isEmpty()) return 0;
        Set<String> sBigrams = bigrams(sentence);
        if (sBigrams.isEmpty()) return 0;
        double intersection = 0;
        for (String bg : qBigrams) {
            if (sBigrams.contains(bg)) intersection++;
        }
        return 2.0 * intersection / (qBigrams.size() + sBigrams.size());
    }

    static Set<String> bigrams(String text) {
        Set<String> result = new HashSet<>();
        for (int i = 0; i < text.length() - 1; i++) {
            result.add(text.substring(i, i + 2));
        }
        return result;
    }

    private static int parsePageNo(Map<String, String> meta) {
        if (meta == null) return 0;
        String v = meta.get("pageNo");
        if (v == null) return 0;
        try { return Integer.parseInt(v); } catch (NumberFormatException e) { return 0; }
    }
}