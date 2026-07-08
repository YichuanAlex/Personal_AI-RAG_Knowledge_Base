package com.winning.ihs.agentrt.rag.api;

import java.util.List;

public record IngestResult(
        int docs,
        int chunks,
        int embedded,
        String format,
        int parsedChars,
        String status,
        List<String> failures,
        String parserName,
        String parserVersion,
        boolean parserAvailable,

        QualityInfo quality
) {

    public record QualityInfo(
            double qualityScore,
            double embeddingRatio,
            double chineseCharRatio,
            int avgChunkChars,
            int maxChunkChars,
            int shortChunks,
            int emptyChunks,
            List<String> warnings
    ) {
        public static final QualityInfo EMPTY = new QualityInfo(
                0, 0, 0, 0, 0, 0, 0, List.of("no_chunks_available")
        );
    }
}
