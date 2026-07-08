package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.HierarchicalChunk;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("切块白盒产物落盘 ChunkArtifactWriter")
class ChunkArtifactWriterTest {

    private Path tempDir;

    @AfterEach
    void cleanup() throws IOException {
        if (tempDir != null && Files.exists(tempDir)) {
            try (var walk = Files.walk(tempDir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                    try { Files.delete(p); } catch (Exception ignored) {}
                });
            }
        }
    }

    private ChunkArtifactWriter createWriter() throws IOException {
        tempDir = Files.createTempDirectory("chunk-writer-test-");
        RagProperties.Artifact config = new RagProperties.Artifact();
        config.setEnabled(true);
        config.setDir(tempDir.toString());
        return new ChunkArtifactWriter(config);
    }

    /** 构造一个 body chunk（缺省 role）。 */
    private static HierarchicalChunk bodyChunk(int seq, int level, List<String> headingPath,
                                                String content, int tokens, int pageNo) {
        return new HierarchicalChunk(seq, content, null, tokens, Map.of(),
                null, List.of(), level, headingPath, List.of(), null, pageNo, null);
    }

    /** 构造一个带 role 的 chunk（header/footer）。 */
    private static HierarchicalChunk roleChunk(int seq, int level, String content,
                                                int tokens, String role) {
        return new HierarchicalChunk(seq, content, null, tokens, Map.of("role", role),
                null, List.of(), level, List.of(), List.of(), null, 0, null);
    }

    /** 构造一个 Table chunk（content 含 "|---" 触发 [TABLE] 判定）。 */
    private static HierarchicalChunk tableChunk(int seq, int level, List<String> headingPath,
                                                  String content, int tokens) {
        return new HierarchicalChunk(seq, content, null, tokens, Map.of(),
                null, List.of(), level, headingPath, List.of("r1"), new double[]{10, 20, 100, 200},
                1, null);
    }

    // ========== Tests ==========

    @Nested
    @DisplayName("chunks.jsonl 校验")
    class JsonlValidation {

        @Test
        @DisplayName("写入 chunks.jsonl，行数等于块数，字段齐全")
        void writesJsonlWithAllFields() throws Exception {
            ChunkArtifactWriter writer = createWriter();
            List<HierarchicalChunk> chunks = List.of(
                    bodyChunk(0, 0, List.of("Intro"), "Introduction text", 5, 1),
                    bodyChunk(1, 1, List.of("Intro", "Details"), "Detail content", 8, 1),
                    roleChunk(2, 0, "Page Header", 3, "header"),
                    roleChunk(3, 0, "Page Footer", 2, "footer")
            );

            writer.write("test-doc", chunks);
            Path jsonl = tempDir.resolve("test-doc/chunks.jsonl");

            assertTrue(Files.exists(jsonl));
            List<String> lines = Files.readAllLines(jsonl);
            assertEquals(4, lines.size());

            // Verify each chunk JSON has all required fields
            for (String line : lines) {
                assertTrue(line.contains("\"chunkId\""));
                assertTrue(line.contains("\"seq\""));
                assertTrue(line.contains("\"chunkLevel\""));
                assertTrue(line.contains("\"headingPath\""));
                assertTrue(line.contains("\"pageNo\""));
                assertTrue(line.contains("\"regionIds\""));
                assertTrue(line.contains("\"tokenCount\""));
                assertTrue(line.contains("\"blockRole\""));
                assertTrue(line.contains("\"contentHash\""));
                assertTrue(line.contains("\"content\""));
            }

            // Check specific field values
            String line0 = lines.get(0);
            assertTrue(line0.contains("\"seq\":0"));
            assertTrue(line0.contains("\"chunkLevel\":0"));
            assertTrue(line0.contains("\"headingPath\":[\"Intro\"]"));
            assertTrue(line0.contains("\"tokenCount\":5"));
            assertTrue(line0.contains("\"blockRole\":\"body\""));
            assertTrue(line0.contains("\"contentHash\""));

            // Header/footer roles
            String line2 = lines.get(2);
            assertTrue(line2.contains("\"blockRole\":\"header\""));
            String line3 = lines.get(3);
            assertTrue(line3.contains("\"blockRole\":\"footer\""));
        }

        @Test
        @DisplayName("table chunk 包含 bbox 和 regionIds")
        void writesTableChunkWithBbox() throws Exception {
            ChunkArtifactWriter writer = createWriter();
            List<HierarchicalChunk> chunks = List.of(
                    tableChunk(0, 0, List.of("Data"), "| H1 | H2 |\n|---|\n| V1 | V2 |", 10)
            );

            writer.write("tbl-doc", chunks);
            Path jsonl = tempDir.resolve("tbl-doc/chunks.jsonl");

            List<String> lines = Files.readAllLines(jsonl);
            assertEquals(1, lines.size());
            String line = lines.get(0);
            assertTrue(line.contains("\"bbox\""));
            assertTrue(line.contains("\"regionIds\":[\"r1\"]"));
            // verify bbox values present
            assertTrue(line.contains("100.0"));
        }

        @Test
        @DisplayName("parent/children 关系字段写入")
        void writesParentChildRelations() throws Exception {
            ChunkArtifactWriter writer = createWriter();
            HierarchicalChunk parent = new HierarchicalChunk(
                    0, "Parent content", null, 5, Map.of(),
                    null, List.of("chunk_1", "chunk_2"), 0, List.of("Root"),
                    List.of(), null, 0, null
            );
            HierarchicalChunk child = new HierarchicalChunk(
                    1, "Child content", null, 3, Map.of(),
                    "chunk_0", List.of(), 1, List.of("Root", "Child"),
                    List.of(), null, 0, null
            );

            writer.write("rel-doc", List.of(parent, child));
            Path jsonl = tempDir.resolve("rel-doc/chunks.jsonl");

            List<String> lines = Files.readAllLines(jsonl);
            String line0 = lines.get(0);
            assertTrue(line0.contains("\"childrenChunkIds\":[\"chunk_1\",\"chunk_2\"]"));
            String line1 = lines.get(1);
            assertTrue(line1.contains("\"parentChunkId\":\"chunk_0\""));
        }

        @Test
        @DisplayName("null 和空 chunks 不写文件")
        void nullAndEmptyChunksSkipWrite() throws Exception {
            ChunkArtifactWriter writer = createWriter();

            // null chunks
            assertDoesNotThrow(() -> writer.write("null-doc", null));
            assertFalse(Files.exists(tempDir.resolve("null-doc")));

            // empty chunks
            assertDoesNotThrow(() -> writer.write("empty-doc", List.of()));
            assertTrue(Files.exists(tempDir.resolve("empty-doc/chunks.jsonl")));
            assertEquals(0, Files.size(tempDir.resolve("empty-doc/chunks.jsonl")));
        }

        @Test
        @DisplayName("null docId 跳过")
        void nullDocId() throws Exception {
            ChunkArtifactWriter writer = createWriter();
            assertDoesNotThrow(() -> writer.write(null, List.of(bodyChunk(0, 0, List.of(), "x", 1, 0))));
        }
    }

    @Nested
    @DisplayName("chunks.md 校验")
    class MarkdownValidation {

        @Test
        @DisplayName("写入 chunks.md，含缩进树、headingPath、标签")
        void writesMarkdownTree() throws Exception {
            ChunkArtifactWriter writer = createWriter();
            List<HierarchicalChunk> chunks = List.of(
                    bodyChunk(0, 0, List.of("Chapter 1"), "Chapter 1 body", 5, 1),
                    tableChunk(1, 1, List.of("Chapter 1", "§1.1"), "| A | B |\n|---|\n| 1 | 2 |", 10),
                    roleChunk(2, 0, "Confidential", 2, "header"),
                    roleChunk(3, 0, "- End -", 1, "footer")
            );

            writer.write("md-doc", chunks);
            Path md = tempDir.resolve("md-doc/chunks.md");

            assertTrue(Files.exists(md));
            String content = Files.readString(md);

            // Header with docId and total chunks
            assertTrue(content.contains("md-doc"));
            assertTrue(content.contains("total chunks: 4"));

            // headingPath in tree
            assertTrue(content.contains("Chapter 1"));
            assertTrue(content.contains("Chapter 1 > §1.1"));

            // Tags
            assertTrue(content.contains("[TABLE]"));
            assertTrue(content.contains("[HEADER]"));
            assertTrue(content.contains("[FOOTER]"));
            assertTrue(content.contains("[BODY]"));

            // chunk IDs
            assertTrue(content.contains("[chunk_0]"));
            assertTrue(content.contains("[chunk_1]"));
            assertTrue(content.contains("[chunk_2]"));
            assertTrue(content.contains("[chunk_3]"));

            // separator lines
            assertTrue(content.contains("=".repeat(70)));

            // token counts
            assertTrue(content.contains("5 tokens"));
            assertTrue(content.contains("10 tokens"));
        }

        @Test
        @DisplayName("parent/children 关系显示在 MD 中")
        void showsParentChildInMd() throws Exception {
            ChunkArtifactWriter writer = createWriter();
            HierarchicalChunk parent = new HierarchicalChunk(
                    0, "Root", null, 3, Map.of(),
                    null, List.of("chunk_1"), 0, List.of("Document"),
                    List.of(), null, 0, null
            );
            HierarchicalChunk child = new HierarchicalChunk(
                    1, "Leaf", null, 2, Map.of(),
                    "chunk_0", List.of(), 1, List.of("Document", "Section"),
                    List.of(), null, 0, null
            );

            writer.write("rel-md", List.of(parent, child));
            String md = Files.readString(tempDir.resolve("rel-md/chunks.md"));

            assertTrue(md.contains("Parent: (none)"));
            assertTrue(md.contains("Parent: chunk_0"));
            assertTrue(md.contains("Children: chunk_1"));
            assertTrue(md.contains("Children: (none)"));
        }
    }

    @Nested
    @DisplayName("writeLedger 校验")
    class LedgerValidation {

        @Test
        @DisplayName("写入 chunk-ledger.json")
        void writesLedger() throws Exception {
            ChunkArtifactWriter writer = createWriter();
            ChunkLedgerReport report = new ChunkLedgerReport(5, 5, List.of(), 4, List.of(),
                    10, 200, 85.0, 0, 1, 0, true, "ok", List.of());

            writer.writeLedger("ledger-doc", report);
            Path ledger = tempDir.resolve("ledger-doc/chunk-ledger.json");

            assertTrue(Files.exists(ledger));
            String content = Files.readString(ledger);
            assertTrue(content.contains("\"totalBlocks\": 5"));
            assertTrue(content.contains("\"status\": \"ok\""));
        }

        @Test
        @DisplayName("null report 跳过")
        void nullReport() throws Exception {
            ChunkArtifactWriter writer = createWriter();
            assertDoesNotThrow(() -> writer.writeLedger("ld", null));
            assertFalse(Files.exists(tempDir.resolve("ld")));
        }
    }

    @Nested
    @DisplayName("容错")
    class FaultTolerance {

        @Test
        @DisplayName("disabled 配置不写任何文件")
        void disabledConfigSkipsWrite() throws Exception {
            tempDir = Files.createTempDirectory("chunk-disabled-");
            RagProperties.Artifact config = new RagProperties.Artifact();
            config.setEnabled(false);
            config.setDir(tempDir.toString());
            ChunkArtifactWriter writer = new ChunkArtifactWriter(config);

            writer.write("x", List.of(bodyChunk(0, 0, List.of(), "x", 1, 0)));
            assertFalse(Files.exists(tempDir.resolve("x")));
        }

        @Test
        @DisplayName("不可写目录不抛异常")
        void unwritableDirDoesNotThrow() throws Exception {
            RagProperties.Artifact config = new RagProperties.Artifact();
            config.setEnabled(true);
            config.setDir("/nonexistent-root/sub");
            ChunkArtifactWriter writer = new ChunkArtifactWriter(config);

            assertDoesNotThrow(() -> writer.write("x", List.of(bodyChunk(0, 0, List.of(), "x", 1, 0))));
        }
    }
}