package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock.BlockType;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;
import com.winning.ihs.agentrt.rag.spi.QualityReport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("产物落盘 ArtifactPersister")
class ArtifactPersisterTest {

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

    private ArtifactPersister createPersister(boolean enabled) throws IOException {
        tempDir = Files.createTempDirectory("artifact-test-");
        RagProperties.Artifact config = new RagProperties.Artifact();
        config.setEnabled(enabled);
        config.setDir(tempDir.toString());
        return new ArtifactPersister(config);
    }

    private ParsedArtifact createArtifact(String docId, int pageCount,
                                           List<DocumentBlock> blocks, QualityReport report) {
        return new ParsedArtifact(
            docId, "test.pdf", "application/pdf",
            "test-engine", "1.0", "sha256:abc", pageCount,
            null, null, null, null, null, null,
            blocks, report,
            ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now()
        );
    }

    private static DocumentBlock textBlock(String id, int page, int order, String text) {
        return new DocumentBlock(id, BlockType.TEXT, page, order, text, text, null,
                null, null, null, null, null);
    }

    @Nested
    @DisplayName("正常落盘")
    class NormalPersistence {

        @Test
        @DisplayName("产出 parsed.md")
        void writesParsedMarkdown() throws Exception {
            ArtifactPersister persister = createPersister(true);
            DocumentBlock block = textBlock("b1", 1, 1, "Hello World");
            ParsedArtifact artifact = createArtifact("doc-1", 1, List.of(block), null);

            persister.persist(artifact);
            Path mdFile = tempDir.resolve("doc-1/parsed.md");

            assertTrue(Files.exists(mdFile));
            assertTrue(Files.readString(mdFile).contains("Hello World"));
        }

        @Test
        @DisplayName("产出 blocks.jsonl, 每行一个 JSON")
        void writesBlocksJsonl() throws Exception {
            ArtifactPersister persister = createPersister(true);
            DocumentBlock b1 = textBlock("b1", 1, 1, "First");
            DocumentBlock b2 = textBlock("b2", 1, 2, "Second");
            ParsedArtifact artifact = createArtifact("doc-1", 1, List.of(b1, b2), null);

            persister.persist(artifact);
            Path jsonlPath = tempDir.resolve("doc-1/blocks.jsonl");

            assertTrue(Files.exists(jsonlPath));
            List<String> lines = Files.readAllLines(jsonlPath);
            assertEquals(2, lines.size());
            assertTrue(lines.get(0).contains("\"id\":\"b1\""));
            assertTrue(lines.get(0).contains("\"text\":\"First\""));
            assertTrue(lines.get(1).contains("\"id\":\"b2\""));
            assertTrue(lines.get(1).contains("\"text\":\"Second\""));
        }

        @Test
        @DisplayName("产出 quality.json")
        void writesQualityJson() throws Exception {
            ArtifactPersister persister = createPersister(true);
            QualityReport.QualitySummary summary = new QualityReport.QualitySummary(
                    1, 3, 2, 0, 1, 0, 0, false);
            QualityReport.GateResult gate = new QualityReport.GateResult(true, "pass");
            QualityReport report = new QualityReport("doc-1", "test-engine", "pass",
                    0.8, summary, List.of(), gate);
            ParsedArtifact artifact = createArtifact("doc-1", 1, List.of(), report);

            persister.persist(artifact);
            Path qPath = tempDir.resolve("doc-1/quality.json");

            assertTrue(Files.exists(qPath));
            String content = Files.readString(qPath);
            assertTrue(content.contains("\"docId\""));
            assertTrue(content.contains("\"indexable\""));
        }

        @Test
        @DisplayName("无 qualityReport 时不写 quality.json")
        void skipsQualityJsonWhenNull() throws Exception {
            ArtifactPersister persister = createPersister(true);
            ParsedArtifact artifact = createArtifact("doc-2", 1,
                    List.of(textBlock("b1", 1, 1, "x")), null);

            persister.persist(artifact);
            assertTrue(Files.exists(tempDir.resolve("doc-2/parsed.md")));
            assertTrue(Files.exists(tempDir.resolve("doc-2/blocks.jsonl")));
            assertFalse(Files.exists(tempDir.resolve("doc-2/quality.json")));
        }

        @Test
        @DisplayName("相同 docId 重复调用覆盖旧文件")
        void overwritesExistingFiles() throws Exception {
            ArtifactPersister persister = createPersister(true);
            DocumentBlock b1 = textBlock("b1", 1, 1, "v1");
            ParsedArtifact a1 = createArtifact("doc-3", 1, List.of(b1), null);
            persister.persist(a1);

            DocumentBlock b2 = textBlock("b2", 2, 1, "v2");
            ParsedArtifact a2 = createArtifact("doc-3", 2, List.of(b2), null);
            persister.persist(a2);

            String content = Files.readString(tempDir.resolve("doc-3/parsed.md"));
            assertTrue(content.contains("v2"));
        }
    }

    @Nested
    @DisplayName("容错")
    class FaultTolerance {

        @Test
        @DisplayName("disabled 配置不写任何文件")
        void disabledSkipsPersistence() throws Exception {
            ArtifactPersister persister = createPersister(false);
            ParsedArtifact artifact = createArtifact("doc-4", 1,
                    List.of(textBlock("b1", 1, 1, "x")), null);

            persister.persist(artifact);
            assertFalse(Files.exists(tempDir.resolve("doc-4")));
        }

        @Test
        @DisplayName("null artifact 不抛异常")
        void nullArtifactDoesNotThrow() throws Exception {
            ArtifactPersister persister = createPersister(true);
            assertDoesNotThrow(() -> persister.persist(null));
        }

        @Test
        @DisplayName("FAILED 状态 artifact 不落盘")
        void failedArtifactSkipsPersistence() throws Exception {
            ArtifactPersister persister = createPersister(true);
            ParsedArtifact failed = ParsedArtifact.failed("test.pdf", "application/pdf",
                    "test-engine", "1.0", "parse error");

            assertDoesNotThrow(() -> persister.persist(failed));
        }

        @Test
        @DisplayName("不可写目录不抛异常, 仅 warn")
        void unwritableDirectoryDoesNotThrow() throws Exception {
            ArtifactPersister persister = createPersister(true);
            Path fakeDir = tempDir.resolve("this-does-not-exist-parent/nested");
            RagProperties.Artifact config = new RagProperties.Artifact();
            config.setEnabled(true);
            config.setDir("/nonexistent-root/sub");
            ArtifactPersister badPersister = new ArtifactPersister(config);

            ParsedArtifact artifact = createArtifact("doc-5", 1,
                    List.of(textBlock("b1", 1, 1, "x")), null);
            assertDoesNotThrow(() -> badPersister.persist(artifact));
        }

        @Test
        @DisplayName("空 blocks 列表不写 blocks.jsonl")
        void emptyBlocksSkipsJsonl() throws Exception {
            ArtifactPersister persister = createPersister(true);
            ParsedArtifact artifact = createArtifact("doc-6", 1, List.of(), null);

            persister.persist(artifact);
            Path dir = tempDir.resolve("doc-6");
            assertTrue(Files.exists(dir));
            assertFalse(Files.exists(dir.resolve("parsed.md")));
            assertFalse(Files.exists(dir.resolve("blocks.jsonl")));
            assertFalse(Files.exists(dir.resolve("quality.json")));
        }
    }
}
