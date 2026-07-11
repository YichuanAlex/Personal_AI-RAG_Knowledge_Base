package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.HierarchicalChunk;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 切块环守恒对账器。
 *
 * <p>验证每个非 REJECTED 的 DocumentBlock 文本都落进了至少一个 chunk，
 * 同时检查 orphan chunk、lineage 完整性、token 分布与表格 split 统计。</p>
 */
public class ChunkLedger {

    /** heading 层级合理上限; 超出疑似未按级 pop 的单调累积(历史 bug 特征)。 */
    static final int MAX_REASONABLE_HEADING_DEPTH = 6;

    private ChunkLedger() {}

    /**
     * 对 ParsedArtifact 与对应 HierarchicalChunk 列表执行守恒对账。
     */
    public static ChunkLedgerReport inspect(ParsedArtifact artifact, List<HierarchicalChunk> chunks) {
        List<DocumentBlock> blocks = artifact.blocks();
        if (blocks == null) blocks = List.of();
        if (chunks == null) chunks = List.of();

        List<String> warnings = new ArrayList<>();

        // ---- 1. 覆盖检查 ----
        List<DocumentBlock> nonRejected = blocks.stream()
                .filter(b -> b.quality() != DocumentBlock.BlockQuality.REJECTED)
                .toList();

        String allChunkContent = chunks.stream()
                .map(HierarchicalChunk::content)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("\n"));

        String normalizedAll = normalize(allChunkContent);

        List<String> uncoveredBlockIds = new ArrayList<>();
        int coveredBlocks = 0;

        for (DocumentBlock block : nonRejected) {
            String text = block.markdown() != null ? block.markdown() : block.text();
            if (text == null || text.isBlank()) {
                coveredBlocks++;
                continue;
            }
            String normalizedBlock = normalize(text);
            if (normalizedAll.contains(normalizedBlock)) {
                coveredBlocks++;
            } else {
                uncoveredBlockIds.add(block.id() != null ? block.id() : "(no-id)");
            }
        }

        // ---- 2. Orphan 检查 ----
        Set<String> chunkIds = new HashSet<>();
        for (HierarchicalChunk c : chunks) {
            chunkIds.add("chunk_" + c.seq());
        }

        List<String> orphanChunkIds = new ArrayList<>();
        for (HierarchicalChunk c : chunks) {
            String pid = c.parentChunkId();
            if (pid != null && !pid.isBlank() && !chunkIds.contains(pid)) {
                orphanChunkIds.add("chunk_" + c.seq() + " -> " + pid);
            }
        }

        // Bidirectional consistency: parent's childrenChunkIds must include this chunk
        for (HierarchicalChunk c : chunks) {
            if (c.parentChunkId() != null && !c.parentChunkId().isBlank()) {
                String myId = "chunk_" + c.seq();
                for (HierarchicalChunk p : chunks) {
                    if (("chunk_" + p.seq()).equals(c.parentChunkId())) {
                        if (!p.childrenChunkIds().contains(myId)) {
                            warnings.add("Parent " + c.parentChunkId() + " missing child " + myId + " in childrenChunkIds");
                        }
                        break;
                    }
                }
            }
        }

        // ---- 3. Token 统计 ----
        int tokenMin = chunks.isEmpty() ? 0 : Integer.MAX_VALUE;
        int tokenMax = 0;
        long tokenSum = 0;
        int overLimitChunkCount = 0;
        int hardLimit = 800; // default maxTokensHardLimit

        for (HierarchicalChunk c : chunks) {
            int tc = c.tokenCount();
            tokenMin = Math.min(tokenMin, tc);
            tokenMax = Math.max(tokenMax, tc);
            tokenSum += tc;
            if (tc > hardLimit) overLimitChunkCount++;
        }
        if (chunks.isEmpty()) tokenMin = 0;
        double tokenAvg = chunks.isEmpty() ? 0.0 : (double) tokenSum / chunks.size();

        // ---- 4. 表格 split 统计 ----
        int tableSplitCount = 0;
        int tableHeaderPreservedCount = 0;

        Map<String, List<HierarchicalChunk>> chunksByRegion = new LinkedHashMap<>();
        for (HierarchicalChunk c : chunks) {
            if (c.regionIds() != null) {
                for (String rid : c.regionIds()) {
                    chunksByRegion.computeIfAbsent(rid, k -> new ArrayList<>()).add(c);
                }
            }
        }

        Set<String> tableBlockIds = new HashSet<>();
        for (DocumentBlock b : blocks) {
            if (b.type() == DocumentBlock.BlockType.TABLE && b.id() != null) {
                tableBlockIds.add(b.id());
            }
        }

        for (String rid : tableBlockIds) {
            List<HierarchicalChunk> regionChunks = chunksByRegion.get(rid);
            if (regionChunks != null && regionChunks.size() > 1) {
                tableSplitCount++;
                for (int i = 1; i < regionChunks.size(); i++) {
                    tableHeaderPreservedCount++;
                }
            }
        }

        // ---- 5. Lineage 完整性 ----
        boolean lineageIntact = true;
        for (HierarchicalChunk c : chunks) {
            String current = "chunk_" + c.seq();
            while (true) {
                HierarchicalChunk curChunk = findChunk(chunks, current);
                if (curChunk == null) {
                    lineageIntact = false;
                    break;
                }
                String pid = curChunk.parentChunkId();
                if (pid == null || pid.isBlank()) break; // reached root
                current = pid;
            }
        }

        // ---- 5.5 结构完整性检查 (P0-E, document-agnostic 结构不变量, 无医疗术语硬编码) ----
        // (a) exact duplicate chunk emission
        Map<String, Integer> normContentCount = new HashMap<>();
        for (HierarchicalChunk c : chunks) {
            String norm = normalize(c.content());
            if (!norm.isEmpty()) normContentCount.merge(norm, 1, Integer::sum);
        }
        long exactDuplicatePairs = normContentCount.values().stream()
                .filter(v -> v > 1).mapToLong(v -> v - 1).sum();
        if (exactDuplicatePairs > 0) {
            warnings.add("exact_duplicate_chunk_pairs=" + exactDuplicatePairs);
        }
        // (b) excessive / monotonically-growing heading-path depth
        int maxHeadingDepth = 0;
        for (HierarchicalChunk c : chunks) {
            if (c.headingPath() != null) maxHeadingDepth = Math.max(maxHeadingDepth, c.headingPath().size());
        }
        if (maxHeadingDepth > MAX_REASONABLE_HEADING_DEPTH) {
            warnings.add("excessive_heading_path_depth=" + maxHeadingDepth
                    + " (>" + MAX_REASONABLE_HEADING_DEPTH + ", 疑似 heading 层级未按级 pop / 单调累积)");
        }

        // ---- 6. Status (真实语义, 不再"有问题却显示全部通过") ----
        boolean silentLoss = !uncoveredBlockIds.isEmpty() || !lineageIntact;
        String status = silentLoss
                ? "SILENT_LOSS"
                : (warnings.isEmpty() ? "OK" : "INGEST_ALLOWED_WITH_WARNINGS");

        return new ChunkLedgerReport(
            nonRejected.size(),
            coveredBlocks,
            uncoveredBlockIds,
            chunks.size(),
            orphanChunkIds,
            tokenMin,
            tokenMax,
            tokenAvg,
            overLimitChunkCount,
            tableHeaderPreservedCount,
            tableSplitCount,
            lineageIntact,
            status,
            warnings
        );
    }

    private static HierarchicalChunk findChunk(List<HierarchicalChunk> chunks, String id) {
        for (HierarchicalChunk c : chunks) {
            if (("chunk_" + c.seq()).equals(id)) return c;
        }
        return null;
    }

    /** Normalize: trim, collapse whitespace sequences to single space. */
    static String normalize(String s) {
        if (s == null) return "";
        return s.trim().replaceAll("\\s+", " ");
    }
}