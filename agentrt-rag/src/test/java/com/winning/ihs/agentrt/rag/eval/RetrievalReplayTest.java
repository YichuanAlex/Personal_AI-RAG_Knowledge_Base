package com.winning.ihs.agentrt.rag.eval;

import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.*;
import com.winning.ihs.agentrt.rag.retrieve.NoopReranker;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.*;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static com.winning.ihs.agentrt.rag.eval.RetrievalReplay.*;
import static org.junit.jupiter.api.Assertions.*;

@Tag("eval")
class RetrievalReplayTest {

    private static final Logger log = LoggerFactory.getLogger(RetrievalReplayTest.class);

    static final Map<String, String> MD_DOCS = RetrievalGoldenBenchmark.MD_DOCS;
    static final Map<String, String> HTML_DOCS = RetrievalGoldenBenchmark.HTML_DOCS;

    private static List<ReplayEntry> replayEntries;
    private static Path reportDir;

    @BeforeAll
    static void setUp() throws Exception {
        var props = new RagProperties();
        props.getSearch().getSmallToBig().setEnabled(false);
        var embedder = new MockEmbedder(props);
        var store = new RagEvalTestBase.InMemoryVectorStore();
        var lexical = new RagEvalTestBase.InMemoryLexicalRetriever(store);

        var registry = new ReaderRegistry();
        registry.register(new JsoupHtmlReader());
        registry.register(new TikaDocumentReader());
        var ingestionPipeline = new IngestionPipeline(
                new FixedSizeChunker(), embedder, store, props, null, registry, null);
        var pipeline = new RetrievalPipeline(embedder, store, lexical, new NoopReranker(), props, null);

        for (var e : MD_DOCS.entrySet())
            ingestionPipeline.execute(new IngestRequest("default", "", e.getKey(),
                    new DocumentSource(e.getValue(), e.getKey(), null, "markdown"), IngestOptions.DEFAULT));
        for (var e : HTML_DOCS.entrySet()) {
            byte[] bytes = e.getValue().getBytes(StandardCharsets.UTF_8);
            ingestionPipeline.execute(new IngestRequest("default", "", e.getKey(),
                    new DocumentSource(null, bytes, e.getKey(), null, "html"), IngestOptions.DEFAULT));
        }

        var ctx = new ReplayContext(pipeline, lexical, embedder, store, store.records, props, "", "default");

        replayEntries = new ArrayList<>();
        for (var q : RetrievalGoldenBenchmark.allQueries()) {
            ReplayEntry entry = analyze(q.id(), q.query(), q.expectedFragments(),
                    q.category(), q.difficulty(), q.docCategory(), ctx);
            replayEntries.add(entry);
        }

        reportDir = Path.of("target", "retrieval-replay");
        Files.createDirectories(reportDir);

        for (var entry : replayEntries) {
            String json = toJson(entry);
            String md = toMarkdown(entry);
            Files.writeString(reportDir.resolve(entry.queryId() + ".json"), json);
            Files.writeString(reportDir.resolve(entry.queryId() + ".md"), md);
        }

        String matrix = buildFailureMatrix(replayEntries, RetrievalGoldenBenchmark.allQueries().size());
        Files.writeString(reportDir.resolve("retrieval-failure-matrix.md"), matrix);

        log.info("Replay written to {} ({} entries)", reportDir.toAbsolutePath(), replayEntries.size());
    }

    @Test
    void allEntriesHaveValidAttribution() {
        Set<FailureAttribution> valid = Set.of(FailureAttribution.values());
        for (var e : replayEntries) {
            if (e.totalFragmentCount() == 0) {
                assertNull(e.attribution(), "Cat3 query " + e.queryId() + " should have null attribution");
                continue;
            }
            if (e.indexedFragmentCount() < e.totalFragmentCount()) {
                assertNotNull(e.attribution(), "Query " + e.queryId() + " with missing fragments must have attribution");
                assertTrue(valid.contains(e.attribution()),
                        "Query " + e.queryId() + " attribution " + e.attribution() + " not in enum");
            }
        }
    }

    @Test
    void attributionMatchesMissingFragments() {
        for (var e : replayEntries) {
            if (e.totalFragmentCount() == 0) continue;
            if (e.indexedFragmentCount() == e.totalFragmentCount()) continue;
            assertNotNull(e.attribution(),
                    "Query " + e.queryId() + " has " + (e.totalFragmentCount() - e.indexedFragmentCount())
                            + " missing fragments but attribution is null");
            assertFalse(e.attributionDetail().isBlank(),
                    "Query " + e.queryId() + " attribution detail should not be blank");
        }
    }

    @Test
    void outputFilesExist() {
        assertTrue(Files.exists(reportDir.resolve("retrieval-failure-matrix.md")),
                "failure matrix file should exist");
        assertTrue(replayEntries.size() > 0, "should have replay entries");
        for (var q : RetrievalGoldenBenchmark.allQueries()) {
            assertTrue(Files.exists(reportDir.resolve(q.id() + ".json")),
                    "JSON file for " + q.id() + " should exist");
            assertTrue(Files.exists(reportDir.resolve(q.id() + ".md")),
                    "MD file for " + q.id() + " should exist");
        }
    }

    @Test
    void failureMatrixFormatComplete() throws Exception {
        String matrix = Files.readString(reportDir.resolve("retrieval-failure-matrix.md"));
        for (var header : List.of("Parsing", "Chunking", "Indexing", "Lexical", "Dense", "Fusion", "Rerank", "S2B")) {
            assertTrue(matrix.contains("| " + header),
                    "Failure matrix should contain " + header + " layer");
        }
    }

    @Test
    void jsonIsValid() throws Exception {
        for (var e : replayEntries) {
            String json = Files.readString(reportDir.resolve(e.queryId() + ".json"));
            assertTrue(json.startsWith("{"), "JSON should start with { for " + e.queryId());
            assertTrue(json.contains("\"failureAttribution\""), "JSON should contain failureAttribution for " + e.queryId());
            assertTrue(json.contains("\"goldenEvidence\""), "JSON should contain goldenEvidence for " + e.queryId());
        }
    }
}