package com.winning.ihs.agentrt.rag.autoconfigure;

import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.IngestionPipeline;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.*;
import com.winning.ihs.agentrt.rag.store.KnowledgeDocRow;
import com.winning.ihs.agentrt.rag.store.KnowledgeMapper;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import com.winning.ihs.agentrt.rag.store.SqliteVectorStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

/**
 * RagService 默认实现 —— 门面，组合摄入/检索管线。
 * 主系统只依赖此接口，底层全部可替换。
 */
public class DefaultRagService implements RagService {

    private static final Logger log = LoggerFactory.getLogger(DefaultRagService.class);

    private final IngestionPipeline ingestionPipeline;
    private final RetrievalPipeline retrievalPipeline;
    private final RagEmbedder embedder;
    private final RagVectorStore vectorStore;
    private final RagLexicalRetriever lexicalRetriever;
    private final RagReranker reranker;
    private final RagProperties properties;

    public DefaultRagService(IngestionPipeline ingestionPipeline,
                             RetrievalPipeline retrievalPipeline,
                             RagEmbedder embedder,
                             RagVectorStore vectorStore,
                             RagLexicalRetriever lexicalRetriever,
                             RagReranker reranker,
                             RagProperties properties) {
        this.ingestionPipeline = ingestionPipeline;
        this.retrievalPipeline = retrievalPipeline;
        this.embedder = embedder;
        this.vectorStore = vectorStore;
        this.lexicalRetriever = lexicalRetriever;
        this.reranker = reranker;
        this.properties = properties;
    }

    @Override public List<KnowledgePassage> retrieve(RagQuery query) { return retrievalPipeline.execute(query); }

    @Override public DebugRetrieveResult retrieveDebug(RagQuery query) {
        return retrievalPipeline.executeDebug(query);
    }

    @Override public List<ChunkTreeNode> listChunksFull(String docId) {
        if (vectorStore instanceof SqliteVectorStore s) {
            return s.listChunksFull(docId);
        }
        if (!(vectorStore instanceof PgVectorStore p)) { return List.of(); }
        return p.mappers().listChunksFull(docId).stream()
                .map(r -> new ChunkTreeNode(r.id(), r.seq(), r.chunkLevel(), r.content(),
                        r.tokenCount(), r.blockRole(), r.bbox(), r.headingPath(),
                        r.parentChunkId(), r.pageNo(), buildNodeMeta(r)))
                .toList();
    }

    private static Map<String, String> buildNodeMeta(com.winning.ihs.agentrt.rag.store.JDBCMappers.ChunkTreeNodeRow r) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        if (r.chunkRole() != null && !r.chunkRole().isBlank()) m.put("chunkRole", r.chunkRole());
        if (r.statementOrdinal() != null && !r.statementOrdinal().isBlank()) m.put("statementOrdinal", r.statementOrdinal());
        return m;
    }
    @Override public IngestResult ingest(IngestRequest request) { return ingestionPipeline.execute(request); }

    @Override public int delete(DeleteRequest request) {
        return vectorStore.deleteByDoc(request.docId(),
                request.workspaceScope() != null ? request.workspaceScope() : "",
                request.collection() != null ? request.collection() : "default");
    }

    @Override public RagHealth health() {
        boolean e = testEmbedder(), s = testStore(), l = testLexical();
        boolean r = properties.getRerank().isEnabled();
        return new RagHealth(e, s, l, r, String.format("embed=%s store=%s lex=%s rerank=%s",
                properties.getEmbedding().getProvider(), properties.getStore().getProvider(),
                "pg_fts", properties.getRerank().getProvider()));
    }

    @Override public List<KnowledgeDoc> listDocs(ListDocsRequest req) {
        if (vectorStore instanceof SqliteVectorStore s) {
            return s.listDocs(nz(req.collection()), nz(req.workspaceScope()),
                    nz(req.keyword()), Math.max(0, req.offset()),
                    req.limit() > 0 ? req.limit() : ListDocsRequest.DEFAULT_LIMIT);
        }
        if (!(vectorStore instanceof PgVectorStore p)) { return List.of(); }
        var rows = p.mappers().listDocs(nz(req.collection()), nz(req.workspaceScope()),
                nz(req.keyword()), Math.max(0, req.offset()),
                req.limit() > 0 ? req.limit() : ListDocsRequest.DEFAULT_LIMIT);
        return rows.stream().map(r -> new KnowledgeDoc(r.getDocId(),
                r.getTitle() != null ? r.getTitle() : "untitled", r.getCollection(), r.getWorkspaceScope(),
                r.getChunkCount(), r.getSourceUri(), nz(r.getSummary()), r.getCreatedAt(), r.getUpdatedAt())).toList();
    }

    @Override public List<KnowledgeChunk> listChunks(String docId) {
        if (vectorStore instanceof SqliteVectorStore s) {
            return s.listChunksByDocId(docId);
        }
        if (!(vectorStore instanceof PgVectorStore p)) { return List.of(); }
        var rows = p.mappers().listChunksByDocId(docId);
        return rows.stream().map(r -> new KnowledgeChunk(
                r.seq(), r.content(), r.contextPrefix(), r.tokenCount())).toList();
    }

    private static String nz(String s) { return s != null ? s : ""; }

    private boolean testEmbedder() { try { embedder.embed("healthcheck"); return true; } catch (Exception ex) { return false; } }
    private boolean testStore()    { try { vectorStore.ensureSchema(embedder.dimension()); return true; } catch (Exception ex) { return false; } }
    private boolean testLexical()  { try { lexicalRetriever.search("test", List.of("test"), 1, null, "", ""); return true; } catch (Exception ex) { return false; } }
}
