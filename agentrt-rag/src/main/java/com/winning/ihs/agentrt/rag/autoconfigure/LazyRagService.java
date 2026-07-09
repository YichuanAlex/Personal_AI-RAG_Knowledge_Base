package com.winning.ihs.agentrt.rag.autoconfigure;

import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.IngestionPipeline;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.*;
import com.winning.ihs.agentrt.rag.store.KnowledgeDocRow;
import com.winning.ihs.agentrt.rag.store.KnowledgeMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * RagService 实现 —— KnowledgeMapper 通过 required=false 注入，兼容无 PG 环境降级。
 */
public class LazyRagService implements RagService {

    private static final Logger log = LoggerFactory.getLogger(LazyRagService.class);

    private final IngestionPipeline ingestionPipeline;
    private final RetrievalPipeline retrievalPipeline;
    private final RagEmbedder embedder;
    private final RagVectorStore vectorStore;
    private final RagLexicalRetriever lexicalRetriever;
    private final RagReranker reranker;
    private final RagProperties properties;
    private final KnowledgeMapper knowledgeMapper;

    public LazyRagService(IngestionPipeline ingestionPipeline,
                          RetrievalPipeline retrievalPipeline,
                          RagEmbedder embedder,
                          RagVectorStore vectorStore,
                          RagLexicalRetriever lexicalRetriever,
                          RagReranker reranker,
                          RagProperties properties,
                          KnowledgeMapper knowledgeMapper) {
        this.ingestionPipeline = ingestionPipeline;
        this.retrievalPipeline = retrievalPipeline;
        this.embedder = embedder;
        this.vectorStore = vectorStore;
        this.lexicalRetriever = lexicalRetriever;
        this.reranker = reranker;
        this.properties = properties;
        this.knowledgeMapper = knowledgeMapper;
    }

    @Override
    public List<KnowledgePassage> retrieve(RagQuery query) {
        return retrievalPipeline.execute(query);
    }

    @Override
    public IngestResult ingest(IngestRequest request) {
        return ingestionPipeline.execute(request);
    }

    @Override public int delete(DeleteRequest request) {
        return vectorStore.deleteByDoc(request.docId(),
                request.workspaceScope() != null ? request.workspaceScope() : "",
                request.collection() != null ? request.collection() : "default");
    }

    @Override public RagHealth health() {
        return new RagHealth(testEmbedder(), testStore(), testLexical(),
                properties.getRerank().isEnabled(),
                String.format("embed=%s store=%s lex=%s rerank=%s",
                        properties.getEmbedding().getProvider(), properties.getStore().getProvider(),
                        "pg_fts", properties.getRerank().getProvider()));
    }

    @Override
    public List<KnowledgeDoc> listDocs(ListDocsRequest req) {
        if (knowledgeMapper == null) {
            log.warn("RAG listDocs: KnowledgeMapper unavailable");
            return List.of();
        }
        List<KnowledgeDocRow> rows = knowledgeMapper.listDocs(
                nz(req.collection()), nz(req.workspaceScope()), nz(req.keyword()),
                Math.max(0, req.offset()), req.limit() > 0 ? req.limit() : ListDocsRequest.DEFAULT_LIMIT);
        return rows.stream().map(r -> new KnowledgeDoc(r.getDocId(),
                r.getTitle() != null ? r.getTitle() : "untitled", r.getCollection(),
                r.getWorkspaceScope(), r.getChunkCount(), r.getSourceUri(),
                r.getSummary() != null ? r.getSummary() : "", r.getCreatedAt(), r.getUpdatedAt())).toList();
    }

    @Override public List<KnowledgeChunk> listChunks(String docId) {
        return List.of();
    }

    @Override public DebugRetrieveResult retrieveDebug(RagQuery query) {
        return retrievalPipeline.executeDebug(query);
    }

    @Override public List<ChunkTreeNode> listChunksFull(String docId) {
        return List.of();
    }

    private static String nz(String s) { return s != null ? s : ""; }

    private boolean testEmbedder() { try { embedder.embed("healthcheck"); return true; } catch (Exception e) { return false; } }
    private boolean testStore()    { try { vectorStore.ensureSchema(embedder.dimension()); return true; } catch (Exception e) { return false; } }
    private boolean testLexical()  { try { lexicalRetriever.search("test", List.of("test"), 1, null, "", ""); return true; } catch (Exception e) { return false; } }
}
