package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.GoldenCorpusExporter;
import com.winning.ihs.agentrt.tools.cli.CliToolScanner;
import com.winning.ihs.agentrt.asset.bundle.BundleRef;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** 从 dgspace 导出 corpus 片段（调试/文档用） */
@Disabled("依赖 dgSpace 环境")
class GoldenCorpusExportTest {

    static boolean dgspacePresent() {
        return ProductionCatalogBench.isDgspacePresent();
    }

    @Test
    @EnabledIf("dgspacePresent")
    void exportSystemTfsCliCorpusSnippet() throws Exception {
        Path toolsRoot = ProductionCatalogBench.DSPACE_TOOLS;
        if (!Files.isDirectory(toolsRoot)) {
            return;
        }
        var refs = java.util.List.of(new BundleRef(toolsRoot.getParent(), 50, "system"));
        var entries = CliToolScanner.scanRoots(refs).stream()
                .filter(e -> "system_tfs".equals(e.packageCode()))
                .limit(5)
                .toList();
        assertThat(entries).isNotEmpty();

        var docs = entries.stream().map(GoldenCorpusExporter::toCliGoldenDocument).toList();
        writeSnippet("exported-cli-corpus-snippet.yaml", GoldenCorpusExporter.toCliCorpusYaml(docs));
    }

    @Test
    @EnabledIf("dgspacePresent")
    void exportEncounterRestCorpusSnippet() throws Exception {
        Path partition = ProductionCatalogBench.DSPACE_REST
                .resolve("winning-winex-encounter-basic-aaio");
        if (!Files.isDirectory(partition)) {
            return;
        }
        var docs = GoldenCorpusExporter.exportRestFromPartition(
                partition, "winning-winex-encounter-basic-aaio");
        assertThat(docs).isNotEmpty();
        var snippet = docs.stream()
                .filter(d -> d.getId().contains("4152-1810-01")
                        || d.getText().contains("科室"))
                .limit(3)
                .toList();
        writeSnippet("exported-rest-corpus-snippet.yaml",
                GoldenCorpusExporter.toRestCorpusYaml(snippet.isEmpty() ? docs.subList(0, 3) : snippet));
    }

    @Test
    @EnabledIf("dgspacePresent")
    void exportMdtmsSkillCorpusSnippet() throws Exception {
        Path skillsDir = ProductionCatalogBench.DSPACE
                .resolve("agents/mdtms/.agent/skills");
        if (!Files.isDirectory(skillsDir)) {
            return;
        }
        var docs = GoldenCorpusExporter.exportSkillsFromDir(skillsDir, "mdtms");
        assertThat(docs).isNotEmpty();
        writeSnippet("exported-skill-corpus-snippet.yaml",
                GoldenCorpusExporter.toSkillCorpusYaml(docs.stream().limit(5).toList()));
    }

    private static void writeSnippet(String fileName, String yaml) throws Exception {
        Path out = Path.of("target", fileName);
        Files.createDirectories(out.getParent());
        Files.writeString(out, yaml);
        System.out.println("Saved " + out.toAbsolutePath());
    }
}
