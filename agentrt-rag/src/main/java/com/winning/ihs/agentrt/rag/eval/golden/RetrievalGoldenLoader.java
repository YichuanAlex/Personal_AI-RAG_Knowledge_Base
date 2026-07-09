package com.winning.ihs.agentrt.rag.eval.golden;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class RetrievalGoldenLoader {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private RetrievalGoldenLoader() {}

    public static void writeGoldenCases(Path jsonlFile, List<RetrievalGoldenCase> cases) throws IOException {
        Files.createDirectories(jsonlFile.getParent());
        var sb = new StringBuilder();
        for (var c : cases) {
            sb.append(MAPPER.writeValueAsString(c)).append('\n');
        }
        Files.writeString(jsonlFile, sb.toString());
    }

    public static List<RetrievalGoldenCase> readGoldenCases(Path jsonlFile) throws IOException {
        if (!Files.exists(jsonlFile)) return List.of();
        var lines = Files.readAllLines(jsonlFile);
        var cases = new ArrayList<RetrievalGoldenCase>(lines.size());
        for (var line : lines) {
            if (line.isBlank()) continue;
            cases.add(MAPPER.readValue(line, RetrievalGoldenCase.class));
        }
        return cases;
    }

    public static void writeQrels(Path qrelsJsonlFile, List<QrelEntry> entries) throws IOException {
        Files.createDirectories(qrelsJsonlFile.getParent());
        var sb = new StringBuilder();
        for (var e : entries) {
            sb.append(MAPPER.writeValueAsString(e)).append('\n');
        }
        Files.writeString(qrelsJsonlFile, sb.toString());
    }

    public static List<QrelEntry> readQrels(Path qrelsJsonlFile) throws IOException {
        if (!Files.exists(qrelsJsonlFile)) return List.of();
        var lines = Files.readAllLines(qrelsJsonlFile);
        var entries = new ArrayList<QrelEntry>(lines.size());
        for (var line : lines) {
            if (line.isBlank()) continue;
            entries.add(MAPPER.readValue(line, QrelEntry.class));
        }
        return entries;
    }

    public record QrelEntry(String queryId, String evidenceId, int grade) {}
}