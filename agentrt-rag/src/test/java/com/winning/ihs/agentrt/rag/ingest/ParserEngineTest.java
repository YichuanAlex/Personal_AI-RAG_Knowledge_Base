package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock.BlockQuality;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock.BlockType;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;
import com.winning.ihs.agentrt.rag.spi.ParserEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ParserEngine 测试")
class ParserEngineTest {

    @Test
    @DisplayName("ParserEngine 名称和 MIME 类型")
    void engineMetadata() {
        ParserEngine engine = buildEngine("fake-reader");

        assertThat(engine.name()).isEqualTo("pdfbox");
        assertThat(engine.supportedMimeTypes()).contains("application/pdf");
    }

    @Test
    @DisplayName("ParserEngine 空字节返回 failed artifact")
    void engineEmptyBytes() {
        ParserEngine engine = buildEngine("empty-reader");

        ParsedArtifact result = engine.parse(new byte[0], "test.pdf", "application/pdf", Map.of());

        assertThat(result)
            .isNotNull()
            .extracting(ParsedArtifact::status)
            .isEqualTo(ParsedArtifact.ArtifactStatus.FAILED);

        assertThat(result.errorMessage()).contains("empty");
    }

    @Test
    @DisplayName("DocumentBlock 记录访问器")
    void documentBlockAccessor() {
        DocumentBlock block = new DocumentBlock(
            "b1", BlockType.TEXT, 1, 1,
            "text", "md", "html",
            new double[]{0, 0, 1, 1},
            List.of("h1"), "/img/path.png",
            Map.of("k", "v"),
            BlockQuality.ACCEPTED
        );

        assertThat(block.id()).isEqualTo("b1");
        assertThat(block.type()).isEqualTo(BlockType.TEXT);
        assertThat(block.pageNumber()).isEqualTo(1);
        assertThat(block.order()).isEqualTo(1);
        assertThat(block.text()).isEqualTo("text");
        assertThat(block.markdown()).isEqualTo("md");
        assertThat(block.html()).isEqualTo("html");
        assertThat(block.bbox()).containsExactly(0, 0, 1, 1);
        assertThat(block.headingPath()).containsExactly("h1");
        assertThat(block.assetPath()).isEqualTo("/img/path.png");
        assertThat(block.metadata()).containsEntry("k", "v");
        assertThat(block.quality()).isEqualTo(BlockQuality.ACCEPTED);
    }

    @Test
    @DisplayName("ParsedArtifact.toLegacyDocument 仅包含 ACCEPTED 的块")
    void artifactToLegacy() {
        List<DocumentBlock> blocks = new ArrayList<>();
        blocks.add(new DocumentBlock(
            "b1", BlockType.TEXT, 1, 1,
            "accepted", "accepted", null,
            null, null, null, null,
            BlockQuality.ACCEPTED
        ));
        blocks.add(new DocumentBlock(
            "b2", BlockType.TEXT, 1, 2,
            "rejected", "rejected", null,
            null, null, null, null,
            BlockQuality.REJECTED
        ));
        blocks.add(new DocumentBlock(
            "b3", BlockType.TEXT, 1, 3,
            "degraded", "degraded", null,
            null, null, null, null,
            BlockQuality.DEGRADED
        ));

        ParsedArtifact artifact = ParsedArtifact.success(
            "test.pdf", "application/pdf", "test", "1.0", 0, null, blocks);

        String legacy = artifact.toLegacyDocument().content();
        assertThat(legacy)
            .contains("accepted")
            .contains("degraded")
            .doesNotContain("rejected");
    }

    private ParserEngine buildEngine(String readerName) {
        return new ParserEngine() {
            @Override
            public String name() { return "pdfbox"; }

            @Override
            public String version() { return "1.0"; }

            @Override
            public List<String> supportedMimeTypes() {
                return List.of("application/pdf");
            }

            @Override
            public ParsedArtifact parse(byte[] rawBytes, String fileName, String mimeType,
                                         Map<String, Object> processConfig) {
                if (rawBytes == null || rawBytes.length == 0) {
                    return ParsedArtifact.failed(fileName, mimeType, "pdfbox", "1.0",
                            "empty bytes in reader " + readerName);
                }
                return ParsedArtifact.success(fileName, mimeType, "pdfbox", "1.0", 0,
                        new String(rawBytes), List.of());
            }
        };
    }
}
