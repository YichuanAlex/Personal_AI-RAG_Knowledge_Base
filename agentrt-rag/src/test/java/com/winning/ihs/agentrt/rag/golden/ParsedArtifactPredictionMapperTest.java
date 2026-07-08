package com.winning.ihs.agentrt.rag.golden;

import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ParsedArtifactPredictionMapperTest {

    @Test
    void mapsAcceptedBlocksIntoPredictedPages() {
        ParsedArtifact artifact = artifact(List.of(
                block("h1", DocumentBlock.BlockType.HEADING, 1, 1, "报告标题", DocumentBlock.BlockQuality.ACCEPTED),
                block("t1", DocumentBlock.BlockType.TABLE, 1, 2, "白细胞 6.5", DocumentBlock.BlockQuality.ACCEPTED),
                block("i1", DocumentBlock.BlockType.IMAGE, 2, 1, "图1", DocumentBlock.BlockQuality.DEGRADED),
                block("r1", DocumentBlock.BlockType.TEXT, 2, 2, "reject", DocumentBlock.BlockQuality.REJECTED)
        ));

        PredictedDocument predicted = ParsedArtifactPredictionMapper.from(artifact);

        assertTrue(predicted.parseSuccess());
        assertEquals(2, predicted.pages().size());
        assertEquals(1, predicted.pages().get(0).detectedTitle());
        assertEquals(1, predicted.pages().get(0).detectedTable());
        assertEquals(List.of("title", "table"), predicted.pages().get(0).readingOrderLabels());
        assertEquals(1, predicted.pages().get(1).detectedFigure());
        assertEquals(1, predicted.pages().get(1).garbledBlockCount());
    }

    @Test
    void failedArtifactMapsToVisibleFailure() {
        ParsedArtifact artifact = ParsedArtifact.failed("x.pdf", "application/pdf", "parser", "1", "timeout");

        PredictedDocument predicted = ParsedArtifactPredictionMapper.from(artifact);

        assertFalse(predicted.parseSuccess());
        assertEquals("timeout", predicted.errorMessage());
    }

    private static ParsedArtifact artifact(List<DocumentBlock> blocks) {
        return new ParsedArtifact("doc-1", "doc.pdf", "application/pdf", "parser", "1", null, 2,
                null, null, null, null, null, null, blocks, null,
                ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now());
    }

    private static DocumentBlock block(String id, DocumentBlock.BlockType type, int page, int order,
                                       String text, DocumentBlock.BlockQuality quality) {
        return new DocumentBlock(id, type, page, order, text, text, null, null,
                List.of(), null, Map.of(), quality);
    }
}
