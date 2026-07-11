package com.winning.ihs.agentrt.rag.ingest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.spi.*;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * P0-A/B/C 因果验证 —— 使用真实 PaddleOCR-VL res.json artifact(未人工构造 block)。
 *
 * <p>链路: raw parsing_res_list.block_label → _normalize_label(与 server.py 对齐)
 * → labelToBlockType + role/level(与 PaddleOcrVlEngine 对齐) → DocumentBlock
 * → HierarchicalChunker → chunks。
 *
 * <p>fixture 来源: 真实 PDF《2022年美国肝病学会…PSC…管理》摘译 经 PaddleOCR-VL 解析的
 * 7 页 res.json(agentrt-rag/src/test/resources/fixtures/psc/page_[1-7].json)。
 */
class PscRealArtifactChunkIntegrityTest {

    private static final ObjectMapper M = new ObjectMapper();
    private final HierarchicalChunker chunker = new HierarchicalChunker();

    private static final String GOLD =
            "对于疑似 PSC 的患者，应进行 3D 磁共振成像";

    // ---------- 复刻 server.py _normalize_label(NEW) ----------
    private static String normalizeLabel(String label) {
        if (label == null) return "text";
        return switch (label.trim().toLowerCase()) {
            case "text", "abstract", "reference_content", "figure_title",
                 "table_title", "formula_number", "algorithm", "vision_footnote" -> "text";
            case "doc_title" -> "doc_title";
            case "title", "section_header", "section_heading" -> "section_heading";
            case "paragraph_title", "paragraph_heading" -> "paragraph_heading";
            case "header" -> "header";
            case "footer", "footer_image" -> "footer";
            case "number", "page_number" -> "page_number";
            case "table" -> "table";
            case "figure", "image", "chart", "seal" -> "figure";
            case "formula", "equation", "equation_isolated", "equation_inline", "inline_formula" -> "formula";
            default -> "text";
        };
    }

    // ---------- 复刻 PaddleOcrVlEngine.labelToBlockType(NEW) ----------
    private static DocumentBlock.BlockType toType(String norm) {
        return switch (norm) {
            case "doc_title", "section_heading", "paragraph_heading", "title" -> DocumentBlock.BlockType.HEADING;
            case "header" -> DocumentBlock.BlockType.HEADER;
            case "footer" -> DocumentBlock.BlockType.FOOTER;
            case "page_number" -> DocumentBlock.BlockType.PAGE_NUMBER;
            case "table" -> DocumentBlock.BlockType.TABLE;
            case "figure", "image" -> DocumentBlock.BlockType.IMAGE;
            case "formula" -> DocumentBlock.BlockType.EQUATION;
            default -> DocumentBlock.BlockType.TEXT;
        };
    }

    private static int headingLevel(String norm) {
        return switch (norm) {
            case "doc_title" -> 1;
            case "section_heading", "title" -> 2;
            case "paragraph_heading" -> 3;
            default -> 0;
        };
    }

    // ---------- 从真实 res.json 构建 DocumentBlock ----------
    private List<DocumentBlock> loadRealBlocks() throws Exception {
        List<DocumentBlock> blocks = new ArrayList<>();
        for (int p = 1; p <= 7; p++) {
            try (InputStream in = getClass().getResourceAsStream("/fixtures/psc/page_" + p + ".json")) {
                assertNotNull(in, "fixture page_" + p + ".json missing");
                JsonNode root = M.readTree(in);
                JsonNode list = root.path("res").path("parsing_res_list");
                assertTrue(list.isArray() && !list.isEmpty(), "page " + p + " parsing_res_list empty");
                int orderInPage = 0; // 还原真实行为: readingOrderIndex 逐页重置(res.json block_order 为 per-page)
                for (JsonNode b : list) {
                    String rawLabel = b.path("block_label").asText("text");
                    String content = b.path("block_content").asText("");
                    if (content == null) content = "";
                    String norm = normalizeLabel(rawLabel);
                    DocumentBlock.BlockType type = toType(norm);
                    Map<String, String> meta = new LinkedHashMap<>();
                    meta.put("rawLabel", rawLabel);
                    int lvl = headingLevel(norm);
                    if (lvl > 0) {
                        meta.put("headingLevel", String.valueOf(lvl));
                    } else if (type == DocumentBlock.BlockType.HEADER) meta.put("blockRole", "header");
                    else if (type == DocumentBlock.BlockType.FOOTER) meta.put("blockRole", "footer");
                    else if (type == DocumentBlock.BlockType.PAGE_NUMBER) meta.put("blockRole", "page_number");

                    blocks.add(new DocumentBlock(
                            "p" + p + ":b" + orderInPage, type, p, orderInPage,
                            content, content, null, null,
                            List.of(), null, meta, DocumentBlock.BlockQuality.ACCEPTED));
                    orderInPage++;
                }
            }
        }
        return blocks;
    }

    private ParsedArtifact artifact(List<DocumentBlock> blocks) {
        return new ParsedArtifact("ui-psc-fixture", "psc.pdf", "application/pdf",
                "paddleocr-vl", "test", null, 7,
                null, null, null, null, null, null,
                blocks, null, ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now());
    }

    // ===== OLD 行为复刻(仅用于 before/after 对比): 单调 heading 栈 =====
    private List<Integer> oldMonotonicDepths(List<DocumentBlock> blocks) {
        List<Integer> depths = new ArrayList<>();
        List<String> stack = new ArrayList<>();
        for (DocumentBlock b : blocks) {
            if (b.type() == DocumentBlock.BlockType.HEADING) {
                stack.add(b.text() == null ? "" : b.text()); // 只 push 不 pop
            }
            depths.add(stack.size());
        }
        return depths;
    }

    @Test
    void realArtifact_chunkIntegrity() throws Exception {
        List<DocumentBlock> blocks = loadRealBlocks();

        // ---- role distribution (after canonical mapping) ----
        Map<DocumentBlock.BlockType, Long> roleDist = blocks.stream()
                .collect(Collectors.groupingBy(DocumentBlock::type, Collectors.counting()));
        System.out.println("[AFTER] block role distribution = " + roleDist);

        // header/footer/page_number 现在被识别(修复前它们全是 TEXT)
        assertTrue(roleDist.getOrDefault(DocumentBlock.BlockType.HEADER, 0L) > 0,
                "header 应被识别为 HEADER, 不再降级 TEXT");
        assertTrue(roleDist.getOrDefault(DocumentBlock.BlockType.FOOTER, 0L) > 0,
                "footer 应被识别为 FOOTER");
        assertTrue(roleDist.getOrDefault(DocumentBlock.BlockType.PAGE_NUMBER, 0L) > 0,
                "number 应被识别为 PAGE_NUMBER");

        // 原始正文编号项 "1. 对不同 PSC..." 必须仍是 TEXT(未被误升为 HEADING)
        DocumentBlock refItem = blocks.stream()
                .filter(b -> b.text() != null && b.text().contains("对不同 PSC 患者群体进行前瞻性的自然病史研究"))
                .findFirst().orElseThrow(() -> new AssertionError("fixture 缺参考项正文"));
        assertEquals(DocumentBlock.BlockType.TEXT, refItem.type(),
                "'1. 对不同 PSC…' 是正文, 必须保持 TEXT");

        // ---- before/after heading-path depth 分布 ----
        List<Integer> oldDepths = oldMonotonicDepths(blocks);
        int oldMax = oldDepths.stream().mapToInt(Integer::intValue).max().orElse(0);
        List<List<String>> newPaths = chunker.deriveHeadingPaths(
                blocks.stream()
                        .filter(b -> b.quality() != DocumentBlock.BlockQuality.REJECTED)
                        .sorted(Comparator.comparingInt(DocumentBlock::order)).toList());
        int newMax = newPaths.stream().mapToInt(List::size).max().orElse(0);
        System.out.println("[BEFORE] monotonic heading-path max depth = " + oldMax);
        System.out.println("[AFTER]  level-aware heading-path max depth = " + newMax);
        assertTrue(oldMax >= 6, "复现历史单调累积(DB 实测 depth 达 7)");
        assertTrue(newMax <= 3, "level-aware 后 heading-path 深度应受层级(1-3)约束, got " + newMax);

        // ---- chunk emission ----
        List<HierarchicalChunk> chunks = chunker.chunk(artifact(blocks), ChunkOptions.HIERARCHICAL);
        System.out.println("[AFTER] emitted chunks = " + chunks.size());

        // ---- exact duplicate = 0 ----
        Map<String, Long> byContent = chunks.stream()
                .collect(Collectors.groupingBy(HierarchicalChunk::content, Collectors.counting()));
        long dupPairs = byContent.values().stream().filter(v -> v > 1).mapToLong(v -> v - 1).sum();
        System.out.println("[AFTER] exact duplicate chunk pairs = " + dupPairs);
        assertEquals(0, dupPairs, "P0-C: 不得有完全重复 chunk");

        // ---- gold evidence chunk 完整性 ----
        List<HierarchicalChunk> goldChunks = chunks.stream()
                .filter(c -> c.content() != null && c.content().contains(GOLD))
                .toList();
        assertFalse(goldChunks.isEmpty(), "gold evidence(3D MRI/MRCP)必须出现在某 chunk");
        System.out.println("[AFTER] gold chunk count = " + goldChunks.size());

        // gold chunk 不得混入非连续脏内容
        String[] contaminants = {
                "特邀编委名单", "按姓氏汉语拼音排序",
                "对不同 PSC 患者群体进行前瞻性的自然病史研究"
        };
        for (HierarchicalChunk g : goldChunks) {
            for (String bad : contaminants) {
                assertFalse(g.content().contains(bad),
                        "gold chunk 不得混入非连续脏内容 '" + bad + "'\nchunk=\n" + g.content());
            }
        }
        HierarchicalChunk g0 = goldChunks.get(0);
        System.out.println("[AFTER] gold chunk headingPath = " + g0.headingPath()
                + " regionIds=" + g0.regionIds() + " page=" + g0.pageNo());
        System.out.println("[AFTER] gold chunk text:\n" + g0.content());

        // ---- 样板(header/footer/page_number)不得混入正文 chunk ----
        // 正文 chunk = 无 blockRole 标记的 chunk;它们不应包含页眉刊头文本
        String headerMarker = "中华肝脏病杂志";
        for (HierarchicalChunk c : chunks) {
            boolean isBoiler = c.metadata() != null && c.metadata().containsKey("blockRole");
            if (!isBoiler && c.content() != null && c.content().contains(GOLD)) {
                assertFalse(c.content().contains(headerMarker),
                        "gold 正文 chunk 不得混入页眉刊头");
            }
        }
    }
}
