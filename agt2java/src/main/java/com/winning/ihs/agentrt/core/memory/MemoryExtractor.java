package com.winning.ihs.agentrt.core.memory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 后台记忆提取器 — Phase 6-1。
 *
 * 设计要点：
 *  ① 互斥检测：主agent已主动写入(ACTIVE)→跳过被动提取
 *  ② ForkedAgent配置：白名单工具(memory_write/append) + 5turn上限
 *  ③ 提取结果经ContentScanner安全扫描
 *  ④ 自动推断type + 来源标记PASSIVE
 */
public class MemoryExtractor {

    private static final Logger log = LoggerFactory.getLogger(MemoryExtractor.class);

    /** 已有主动写入的会话集合 — 互斥检测 */
    private static final Set<String> sessionsWithActiveWrites = ConcurrentHashMap.newKeySet();

    // ── 互斥检测 ──

    /** 标记会话已有主动写入(ACTIVE source) */
    public static void markSessionWrite(String sessionId) {
        if (sessionId != null) {
            sessionsWithActiveWrites.add(sessionId);
        }
    }

    /** 检查会话是否已有主动写入 */
    public static boolean hasMemoryWritesSince(String sessionId) {
        return sessionId != null && sessionsWithActiveWrites.contains(sessionId);
    }

    /** 判断是否应跳过提取(互斥) */
    public static boolean shouldSkipExtraction(String sessionId) {
        return hasMemoryWritesSince(sessionId);
    }

    /** 清理会话追踪(会话结束后) */
    public static void clearSessionTracking(String sessionId) {
        if (sessionId != null) {
            sessionsWithActiveWrites.remove(sessionId);
        }
    }

    // ── ForkedAgent 配置 ──

    /** ForkedAgent配置 — 白名单工具 + turn上限 */
    public static class ForkedAgentConfig {
        private static final int MAX_TURN_LIMIT = 5;
        private static final List<String> WHITELIST_TOOLS = List.of("memory_write", "memory_append");

        public static int getMaxTurns() { return MAX_TURN_LIMIT; }
        public static List<String> getWhitelistTools() { return WHITELIST_TOOLS; }
    }

    // ── 安全扫描 + 分类 ──

    /** 扫描提取结果并自动推断类型 */
    public static ExtractionResult scanAndClassify(String content, String path) {
        if (content == null || content.isEmpty()) {
            return ExtractionResult.safe(content, MemoryType.PROJECT_FACT, path);
        }

        ContentScanner.ScanResult scan = ContentScanner.scan(content);
        if (scan.isDanger()) {
            return ExtractionResult.blocked(scan.getReasons().toString(), path);
        }

        MemoryType type = MemoryType.inferFromPath(path);
        // 如果路径推断得出大类，尝试用内容推断子类
        if (type.isCategory() || type == MemoryType.PROJECT_FACT) {
            MemoryType contentBased = MemoryType.inferFromContent(content);
            if (contentBased.isSubType()) {
                type = contentBased;
            }
        }

        return ExtractionResult.safe(content, type, path);
    }

    // ── 提取主流程 ──

    /** 从会话transcript提取记忆 — 使用传入的directory/userId */
    public static ExtractionResult extract(String sessionId, String userId, String directory, List<String> transcript) {
        // 互斥检测
        if (shouldSkipExtraction(sessionId)) {
            return ExtractionResult.blocked("MUTUAL_EXCLUSION: active writes detected", "skipped");
        }

        if (transcript == null || transcript.isEmpty()) {
            return ExtractionResult.safe("", MemoryType.PROJECT_FACT, "", directory, userId);
        }

        String cappedTranscript = capTranscript(transcript);

        // 尝试使用LLM提取 — 若不可用则用启发式降级
        String extractedContent = extractWithHeuristic(cappedTranscript);
        if (extractedContent == null || extractedContent.isEmpty()) {
            return ExtractionResult.safe("", MemoryType.PROJECT_FACT, "", directory, userId);
        }

        String path = "extracted/" + sessionId + "/summary";
        ExtractionResult result = scanAndClassify(extractedContent, path);
        // 重新构建结果携带directory/userId
        if (result.isSafe()) {
            result = ExtractionResult.safe(result.getContent(), result.getType(), result.getPath(), directory, userId);
        }

        // 清理会话追踪
        clearSessionTracking(sessionId);

        return result;
    }

    /** 截断transcript到5turn上限(每turn=1user+1assistant) */
    public static String capTranscript(List<String> transcript) {
        int maxMessages = ForkedAgentConfig.getMaxTurns() * 2; // 5 turns = 10 messages
        List<String> capped = transcript.size() <= maxMessages
            ? transcript
            : transcript.subList(0, maxMessages);
        StringBuilder sb = new StringBuilder();
        for (String line : capped) {
            sb.append(line).append("\n");
        }
        return sb.toString();
    }

    /** 启发式提取 — 无LLM时的降级方案 */
    private static String extractWithHeuristic(String transcript) {
        // 简单启发式：提取包含偏好/身份/反馈关键词的行
        List<String> keywords = List.of("我喜欢", "我讨厌", "我是", "偏好", "不要", "I prefer",
            "I am", "don't", "always", "never", "纠正", "feedback", "错误", "wrong", "correct");
        StringBuilder extracted = new StringBuilder();
        for (String line : transcript.split("\n")) {
            String lower = line.toLowerCase();
            for (String kw : keywords) {
                if (lower.contains(kw.toLowerCase())) {
                    extracted.append(line.trim()).append("; ");
                    break;
                }
            }
        }
        if (extracted.length() > 0) {
            return extracted.toString();
        }
        // 无关键词匹配→降级返回首尾摘要
        String[] lines = transcript.split("\n");
        if (lines.length <= 2) return transcript.trim();
        return lines[0].trim() + " ... " + lines[lines.length - 1].trim();
    }

    // ── ExtractionResult ──

    /** 提取结果 — 含安全状态、内容、类型、来源、directory/userId */
    public static class ExtractionResult {
        private final boolean safe;
        private final String content;
        private final MemoryType type;
        private final String path;
        private final String directory;
        private final String userId;
        private final List<String> reasons;
        private final MemorySource source;
        private final double initConfidence;

        private ExtractionResult(boolean safe, String content, MemoryType type, String path,
                                 String directory, String userId, List<String> reasons,
                                 MemorySource source, double initConfidence) {
            this.safe = safe;
            this.content = content;
            this.type = type;
            this.path = path;
            this.directory = directory;
            this.userId = userId;
            this.reasons = reasons;
            this.source = source;
            this.initConfidence = initConfidence;
        }

        public static ExtractionResult safe(String content, MemoryType type, String path) {
            return new ExtractionResult(true, content, type, path, null, null, List.of(),
                MemorySource.PASSIVE, MemorySource.PASSIVE.getInitConfidence());
        }

        public static ExtractionResult safe(String content, MemoryType type, String path,
                                              String directory, String userId) {
            return new ExtractionResult(true, content, type, path, directory, userId, List.of(),
                MemorySource.PASSIVE, MemorySource.PASSIVE.getInitConfidence());
        }

        public static ExtractionResult blocked(String reason, String path) {
            return new ExtractionResult(false, "", null, path, null, null, List.of(reason), null, 0);
        }

        public boolean isSafe() { return safe; }
        public String getContent() { return content; }
        public MemoryType getType() { return type; }
        public String getPath() { return path; }
        public String getDirectory() { return directory; }
        public String getUserId() { return userId; }
        public List<String> getReasons() { return reasons; }
        public MemorySource getSource() { return source; }
        public double getInitConfidence() { return initConfidence; }
    }
}