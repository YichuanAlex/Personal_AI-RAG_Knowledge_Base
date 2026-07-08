package com.winning.ihs.agentrt.rag.ingest;

import java.util.List;
import java.util.StringJoiner;

/**
 * 切块环守恒对账 + 质量报告。
 *
 * <p>等价于 ledger.json(detected==recognized+dropped+ignored 守恒) + quality.json。
 * 核心是证明"零内容丢失": 每个非 REJECTED 的 DocumentBlock 文本都落进了至少一个 chunk。</p>
 */
public class ChunkLedgerReport {
    private final int totalBlocks;
    private final int coveredBlocks;
    private final List<String> uncoveredBlockIds;
    private final int totalChunks;
    private final List<String> orphanChunkIds;
    private final int tokenMin;
    private final int tokenMax;
    private final double tokenAvg;
    private final int overLimitChunkCount;
    private final int tableHeaderPreservedCount;
    private final int tableSplitCount;
    private final boolean lineageIntact;
    private final String status;
    private final List<String> warnings;

    /** 全参构造器。 */
    public ChunkLedgerReport(
        int totalBlocks, int coveredBlocks, List<String> uncoveredBlockIds,
        int totalChunks, List<String> orphanChunkIds,
        int tokenMin, int tokenMax, double tokenAvg,
        int overLimitChunkCount,
        int tableHeaderPreservedCount, int tableSplitCount,
        boolean lineageIntact, String status, List<String> warnings
    ) {
        this.totalBlocks = totalBlocks;
        this.coveredBlocks = coveredBlocks;
        this.uncoveredBlockIds = uncoveredBlockIds;
        this.totalChunks = totalChunks;
        this.orphanChunkIds = orphanChunkIds;
        this.tokenMin = tokenMin;
        this.tokenMax = tokenMax;
        this.tokenAvg = tokenAvg;
        this.overLimitChunkCount = overLimitChunkCount;
        this.tableHeaderPreservedCount = tableHeaderPreservedCount;
        this.tableSplitCount = tableSplitCount;
        this.lineageIntact = lineageIntact;
        this.status = status;
        this.warnings = warnings;
    }

    /** 无参构造器（向后兼容 stub 调用）。 */
    public ChunkLedgerReport() {
        this(0, 0, List.of(), 0, List.of(), 0, 0, 0.0, 0, 0, 0, true, "OK", List.of());
    }

    // === accessors (record-style) ===

    public int totalBlocks() { return totalBlocks; }
    public int coveredBlocks() { return coveredBlocks; }
    public List<String> uncoveredBlockIds() { return uncoveredBlockIds; }
    public int totalChunks() { return totalChunks; }
    public List<String> orphanChunkIds() { return orphanChunkIds; }
    public int tokenMin() { return tokenMin; }
    public int tokenMax() { return tokenMax; }
    public double tokenAvg() { return tokenAvg; }
    public int overLimitChunkCount() { return overLimitChunkCount; }
    public int tableHeaderPreservedCount() { return tableHeaderPreservedCount; }
    public int tableSplitCount() { return tableSplitCount; }
    public boolean lineageIntact() { return lineageIntact; }
    public String status() { return status; }
    public List<String> warnings() { return warnings; }

    /** 手写 JSON 序列化，不引新依赖。 */
    public String toJson() {
        StringBuilder sb = new StringBuilder(256);
        sb.append("{\n");
        sb.append("  \"totalBlocks\": ").append(totalBlocks).append(",\n");
        sb.append("  \"coveredBlocks\": ").append(coveredBlocks).append(",\n");
        sb.append("  \"uncoveredBlockIds\": ").append(jsonArray(uncoveredBlockIds)).append(",\n");
        sb.append("  \"totalChunks\": ").append(totalChunks).append(",\n");
        sb.append("  \"orphanChunkIds\": ").append(jsonArray(orphanChunkIds)).append(",\n");
        sb.append("  \"tokenMin\": ").append(tokenMin).append(",\n");
        sb.append("  \"tokenMax\": ").append(tokenMax).append(",\n");
        sb.append("  \"tokenAvg\": ").append(String.format("%.1f", tokenAvg)).append(",\n");
        sb.append("  \"overLimitChunkCount\": ").append(overLimitChunkCount).append(",\n");
        sb.append("  \"tableHeaderPreservedCount\": ").append(tableHeaderPreservedCount).append(",\n");
        sb.append("  \"tableSplitCount\": ").append(tableSplitCount).append(",\n");
        sb.append("  \"lineageIntact\": ").append(lineageIntact).append(",\n");
        sb.append("  \"status\": \"").append(escapeJson(status)).append("\",\n");
        sb.append("  \"warnings\": ").append(jsonArray(warnings)).append("\n");
        sb.append("}");
        return sb.toString();
    }

    private static String jsonArray(List<String> list) {
        if (list == null || list.isEmpty()) return "[]";
        StringJoiner sj = new StringJoiner("\", \"", "[\"", "\"]");
        for (String s : list) sj.add(escapeJson(s));
        return sj.toString();
    }

    static String escapeJson(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"'  -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default   -> sb.append(c);
            }
        }
        return sb.toString();
    }
}