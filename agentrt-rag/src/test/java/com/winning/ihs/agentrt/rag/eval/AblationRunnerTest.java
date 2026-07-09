package com.winning.ihs.agentrt.rag.eval;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Tag("eval")
class AblationRunnerTest {

    private static final Logger log = LoggerFactory.getLogger(AblationRunnerTest.class);

    @Test
    void runAllWithMock() throws Exception {
        var props = new RagProperties();
        props.getEmbedding().setApiKey("mock-key");
        props.getEmbedding().setBaseUrl("https://mock.api");
        props.getEmbedding().setModel("mock");
        props.getEmbedding().setDimension(32);
        props.getRerank().setEnabled(false);
        props.getSearch().getSmallToBig().setEnabled(false);
        props.setTopK(8);
        props.setMinScore(0.0);

        var runner = new AblationRunner(props);
        var results = runner.runAll(true);

        assertEquals(5, results.size(), "Must have 5 ablation modes");
        for (var r : results) {
            var m = r.metrics();
            // 核心检索指标: 仅 answerable(35), 有空值也正常(无答案返回)
            assertTrue(m.containsKey("recall@1"), "recall@1 missing in " + r.mode());
            assertTrue(m.containsKey("MRR@10"), "MRR@10 missing in " + r.mode());
            assertTrue(m.containsKey("nDCG@10"), "nDCG@10 missing in " + r.mode());

            // 新指标: 全部 case(43) 参加
            assertTrue(m.containsKey("HardNegativeRejectionRate"),
                "HardNegativeRejectionRate missing in " + r.mode());

            // 新指标: 5 条 unanswerable 参加
            assertTrue(m.containsKey("UnanswerablePrecision"),
                "UnanswerablePrecision missing in " + r.mode());

            log.info("Mock {}: recall@5={} HardNegRej={} UnansPrec={}",
                r.mode(),
                String.format("%.4f", m.getOrDefault("recall@5", 0.0)),
                String.format("%.4f", m.getOrDefault("HardNegativeRejectionRate", 0.0)),
                String.format("%.4f", m.getOrDefault("UnanswerablePrecision", 0.0)));
        }
    }

    @Test
    void runAllAblationsWithRealBge() throws Exception {
        String apiKey = System.getenv("SILICONFLOW_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            apiKey = System.getProperty("SILICONFLOW_API_KEY", "");
        }
        assumeTrue(apiKey != null && !apiKey.isBlank(),
            "SILICONFLOW_API_KEY not set — skipping real BGE test");
        log.info("SILICONFLOW_API_KEY length={}", apiKey.length());

        var props = new RagProperties();
        props.getEmbedding().setApiKey(apiKey);
        props.getEmbedding().setBaseUrl("https://api.siliconflow.cn");
        props.getEmbedding().setModel("BAAI/bge-m3");
        props.getEmbedding().setDimension(1024);
        props.getRerank().setEnabled(true);
        props.getRerank().setApiKey(apiKey);
        props.getRerank().setBaseUrl("https://api.siliconflow.cn");
        props.getRerank().setProvider("BAAI/bge-reranker-v2-m3");
        props.getRerank().setTopN(5);
        props.getSearch().getSmallToBig().setEnabled(false);
        props.setTopK(8);
        props.setMinScore(0.0);

        var runner = new AblationRunner(props);
        assumeTrue(runner.isRealBgeAvailable(), "Real BGE must be available");

        var results = runner.runAll(false);

        assertEquals(5, results.size(), "Must have 5 ablation modes");
        for (var r : results) {
            log.info("Mode {}: recall@5={} MRR@10={} nDCG@10={} EvCov@10={} LatencyP50={}ms",
                    r.mode(),
                    String.format("%.4f", r.metrics().getOrDefault("recall@5", 0.0)),
                    String.format("%.4f", r.metrics().getOrDefault("MRR@10", 0.0)),
                    String.format("%.4f", r.metrics().getOrDefault("nDCG@10", 0.0)),
                    String.format("%.4f", r.metrics().getOrDefault("EvidenceCoverage@10", 0.0)),
                    String.format("%.0f", r.metrics().getOrDefault("LatencyP50ms", 0.0)));
        }

        Path outDir = Path.of("target", "retrieval-ablation");
        AblationRunner.writeReport(results, outDir, true);

        log.info("Ablation reports written to {}", outDir.toAbsolutePath());
    }
}
