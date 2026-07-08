package com.winning.ihs.agentrt.rag.ingest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;
import com.winning.ihs.agentrt.rag.spi.QualityReport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class ArtifactPersister {
    private static final Logger log = LoggerFactory.getLogger(ArtifactPersister.class);
    private static final ObjectMapper mapper = new ObjectMapper();

    private final RagProperties.Artifact config;

    public ArtifactPersister(RagProperties.Artifact config) { this.config = config; }

    public void persist(ParsedArtifact artifact) {
        if (!config.isEnabled() || artifact == null) return;

        String docId = artifact.docId();
        if (docId == null || docId.isEmpty()) return;

        try {
            Path docDir = resolveDir(docId);
            Files.createDirectories(docDir);

            String md = artifact.markdown();
            if (md != null && !md.isEmpty()) {
                Files.writeString(docDir.resolve("parsed.md"), md);
            }

            List<DocumentBlock> blocks = artifact.blocks();
            if (blocks != null && !blocks.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (DocumentBlock b : blocks) {
                    sb.append(mapper.writeValueAsString(b)).append('\n');
                }
                Files.writeString(docDir.resolve("blocks.jsonl"), sb.toString());
            }

            QualityReport report = artifact.qualityReport();
            if (report != null) {
                Files.writeString(docDir.resolve("quality.json"),
                        mapper.writerWithDefaultPrettyPrinter().writeValueAsString(report));
            }

            log.info("Artifact persisted: docId={}, dir={}, blocks={}",
                    docId, docDir, blocks != null ? blocks.size() : 0);
        } catch (Exception e) {
            log.warn("Artifact persist failed for {}: {}", docId, e.getMessage());
        }
    }

    Path resolveDir(String docId) {
        return Path.of(config.getDir(), docId);
    }
}
