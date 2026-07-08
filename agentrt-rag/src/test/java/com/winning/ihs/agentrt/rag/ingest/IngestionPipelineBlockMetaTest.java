package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class IngestionPipelineBlockMetaTest {

    @Test
    void blockOffsetsSkipRejectedBlocks() {
        ParsedArtifact artifact = artifact(List.of(
                block("b1", 1, 1, "第一页", DocumentBlock.BlockQuality.ACCEPTED),
                block("b2", 2, 1, "第二页", DocumentBlock.BlockQuality.REJECTED)
        ));

        String offsets = IngestionPipeline.blockOffsets(artifact);

        assertTrue(offsets.contains("b1"));
        assertFalse(offsets.contains("b2"));
    }

    @Test
    void resolveBlockMetaFindsSourcePage() {
        ParsedArtifact artifact = artifact(List.of(
                block("b1", 1, 1, "第一页内容", DocumentBlock.BlockQuality.ACCEPTED),
                block("b2", 2, 1, "第二页内容", DocumentBlock.BlockQuality.ACCEPTED)
        ));
        String markdown = artifact.markdown();
        String offsets = IngestionPipeline.blockOffsets(artifact);

        Map<String, String> meta = IngestionPipeline.resolveBlockMeta(markdown, "第二页内容", offsets);

        assertEquals("b2", meta.get("block_id"));
        assertEquals("2", meta.get("page_number"));
        assertEquals("TEXT", meta.get("block_type"));
        assertEquals("1", meta.get("block_order"));
    }

    private static ParsedArtifact artifact(List<DocumentBlock> blocks) {
        return new ParsedArtifact("doc-1", "doc.pdf", "application/pdf", "parser", "1", null, 2,
                null, null, null, null, null, null, blocks, null,
                ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now());
    }

    private static DocumentBlock block(String id, int page, int order, String text,
                                       DocumentBlock.BlockQuality quality) {
        return new DocumentBlock(id, DocumentBlock.BlockType.TEXT, page, order, text, text, null, null,
                List.of(), null, Map.of(), quality);
    }
}
