package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.export.GoldenCorpusExporter;
import com.winning.ihs.agentrt.find.bench.runner.MetricsCalculator;
import com.winning.ihs.agentrt.tools.cli.CliFindSearch;
import com.winning.ihs.agentrt.tools.cli.CliGoldenBridge;
import com.winning.ihs.agentrt.tools.cli.CliToolScanner;
import com.winning.ihs.agentrt.core.bundle.BundleRef;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

/** 从 dgspace 导出 CLI corpus + 校验 P-OPT 全 case Hit@1 */
class GoldenCorpusExportTest {

    private static final Path DSPACE_SYSTEM_TOOLS =
            Paths.get("..", "dgspace", "system", "tools").normalize();

    @Test
    void exportSystemTfsCorpusSnippet() throws Exception {
        Path tfsTools = DSPACE_SYSTEM_TOOLS.resolve("system_tfs");
        if (!Files.isDirectory(tfsTools)) {
            return;
        }
        var refs = java.util.List.of(new BundleRef(tfsTools.getParent().getParent(), 50, "system"));
        var entries = CliToolScanner.scanRoots(refs).stream()
                .filter(e -> "system_tfs".equals(e.packageCode()))
                .limit(5)
                .toList();
        assertThat(entries).isNotEmpty();

        var docs = entries.stream().map(GoldenCorpusExporter::toGoldenDocument).toList();
        String yaml = GoldenCorpusExporter.toCorpusYaml(docs);

        Path out = Path.of("target/exported-cli-corpus-snippet.yaml");
        Files.createDirectories(out.getParent());
        Files.writeString(out, yaml);

        System.out.println("Exported " + docs.size() + " CLI tools to " + out.toAbsolutePath());
        System.out.println(yaml);
    }

    @Test
    void cliGoldenAllCasesHitAt1() {
        var dataset = new com.winning.ihs.agentrt.find.bench.loader.GoldenDatasetLoader()
                .loadFromClasspath("find/bench/cli.golden.yaml");
        var entries = CliGoldenBridge.toCliToolEntries(dataset.corpus());
        CliFindSearch findSearch = CliFindSearch.build(entries);

        for (var c : dataset.cases()) {
            var ranked = findSearch.search(c.query(), dataset.topK());
            assertThat(MetricsCalculator.hitAt1(ranked, c.relevant()))
                    .as("case %s query='%s' top=%s", c.id(), c.query(),
                            ranked.isEmpty() ? "[]" : ranked.get(0).document().getId())
                    .isEqualTo(1.0);
        }
    }
}
