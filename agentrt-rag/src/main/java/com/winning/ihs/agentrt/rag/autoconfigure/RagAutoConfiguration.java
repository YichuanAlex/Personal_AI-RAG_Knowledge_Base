package com.winning.ihs.agentrt.rag.autoconfigure;

import com.winning.ihs.agentrt.rag.api.RagService;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.*;
import com.winning.ihs.agentrt.rag.retrieve.*;
import com.winning.ihs.agentrt.rag.spi.*;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@ConditionalOnProperty(prefix = "agentrt.rag", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(RagProperties.class)
public class RagAutoConfiguration {
    private static final Logger log = LoggerFactory.getLogger(RagAutoConfiguration.class);

    @Bean @ConditionalOnMissingBean
    RagService ragService(IngestionPipeline ip, RetrievalPipeline rp,
                          RagEmbedder e, RagVectorStore vs, RagLexicalRetriever l, RagReranker rr,
                          RagProperties p) {
        DefaultRagService svc = new DefaultRagService(ip, rp, e, vs, l, rr, p);
        RagService.Holder.INSTANCE = svc;
        log.info("RagService initialized: embed={}", p.getEmbedding().getProvider());
        return svc;
    }

    @Bean @ConditionalOnMissingBean RagChunker chunker() { return new FixedSizeChunker(); }

    @Bean @ConditionalOnMissingBean
    RagReranker reranker(RagProperties p) { return p.getRerank().isEnabled() ? new BgeReranker(p) : new NoopReranker(); }

    @Bean @ConditionalOnProperty(prefix = "agentrt.rag.store", name = "provider", havingValue = "pgvector", matchIfMissing = true)
    RagVectorStore store(RagProperties p,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            @org.springframework.beans.factory.annotation.Qualifier("agentrtDataSource") javax.sql.DataSource agentrtDs,
            @org.springframework.beans.factory.annotation.Value("${agentrt.datasource.url:}") String url,
            @org.springframework.beans.factory.annotation.Value("${agentrt.datasource.username:}") String user,
            @org.springframework.beans.factory.annotation.Value("${agentrt.datasource.password:}") String pass) {
        javax.sql.DataSource ds = agentrtDs;
        if (ds == null) {
            log.info("RAG store: pgvector (self-contained HikariCP — agentrtDataSource not available)");
            var hds = new com.zaxxer.hikari.HikariDataSource();
            hds.setDriverClassName("org.postgresql.Driver");
            hds.setJdbcUrl(url); hds.setUsername(user); hds.setPassword(pass);
            hds.setPoolName("rag-pool"); hds.setMinimumIdle(1); hds.setMaximumPoolSize(3);
            ds = hds;
        } else {
            log.info("RAG store: pgvector (Spring-managed agentrtDataSource)");
        }
        return new PgVectorStore(p, ds);
    }

    @Bean @ConditionalOnMissingBean
    RagLexicalRetriever lexical(RagVectorStore vs) { return new PgLexicalRetriever((PgVectorStore) vs); }

    @Bean @ConditionalOnProperty(prefix = "agentrt.rag.embedding", name = "provider", havingValue = "bge", matchIfMissing = true)
    RagEmbedder bge(@org.springframework.beans.factory.annotation.Autowired(required = false) EmbeddingModel em, RagProperties p) {
        return em != null ? new BgeEmbedder(em, p) : new MockEmbedder(p);
    }

    @Bean @ConditionalOnProperty(prefix = "agentrt.rag.embedding", name = "provider", havingValue = "mock")
    RagEmbedder mock(RagProperties p) { return new MockEmbedder(p); }

    @Bean @ConditionalOnMissingBean PdfDocumentReader pdf() { return new PdfDocumentReader(); }
    @Bean @ConditionalOnMissingBean MedicalEntityTagger tagger() { return new MedicalEntityTagger(); }

    @Bean @ConditionalOnMissingBean @ConditionalOnBean(org.springframework.ai.chat.model.ChatModel.class)
    Contextualizer ctx(org.springframework.ai.chat.client.ChatClient.Builder b, RagProperties p) { return new Contextualizer(b, p); }

    @Bean @ConditionalOnMissingBean @ConditionalOnBean(org.springframework.ai.chat.model.ChatModel.class)
    QueryTransformer qt(org.springframework.ai.chat.client.ChatClient.Builder b, RagProperties p) { return new QueryTransformer(b, p); }

    @Bean @ConditionalOnMissingBean
    IngestionPipeline ip(RagChunker c, RagEmbedder e, RagVectorStore vs, RagProperties p,
                         @org.springframework.beans.factory.annotation.Autowired(required = false) Contextualizer ctx,
                         PdfDocumentReader pdf, MedicalEntityTagger t) {
        return new IngestionPipeline(c, e, vs, p, ctx, pdf, t);
    }

    @Bean @ConditionalOnMissingBean
    RetrievalPipeline rp(RagEmbedder e, RagVectorStore vs, RagLexicalRetriever l, RagReranker rr,
                         RagProperties p,
                         @org.springframework.beans.factory.annotation.Autowired(required = false) QueryTransformer qt) {
        return new RetrievalPipeline(e, vs, l, rr, p, qt);
    }
}
