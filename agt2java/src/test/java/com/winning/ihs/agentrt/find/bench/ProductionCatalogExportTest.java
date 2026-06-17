package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** 从 dgspace 导出生产 catalog golden 草稿（供人工审查，非 CI 数据源） */
@Disabled("依赖 dgSpace 环境")
class ProductionCatalogExportTest {

    static boolean dgspacePresent() {
        return ProductionCatalogBench.isDgspacePresent();
    }

    @Test
    @EnabledIf("dgspacePresent")
    void exportRestCatalogDraft() throws Exception {
        EvalDataset draft = ProductionCatalogBench.buildRestDataset();
        writeDraft("rest-catalog-golden-draft.yaml", draft,
                "dgspace REST catalog — auto-generated queries validated by P-OPT");
        assertThat(draft.cases()).isNotEmpty();
    }

    @Test
    @EnabledIf("dgspacePresent")
    void exportSkillCatalogDraft() throws Exception {
        EvalDataset draft = ProductionCatalogBench.buildSkillDataset();
        writeDraft("skill-catalog-golden-draft.yaml", draft,
                "dgspace Skill catalog — auto-generated queries validated by P-OPT");
        assertThat(draft.cases()).isNotEmpty();
    }

    @Test
    @EnabledIf("dgspacePresent")
    void exportCliCatalogDraft() throws Exception {
        EvalDataset draft = ProductionCatalogBench.buildCliDataset();
        writeDraft("cli-catalog-golden-draft.yaml", draft,
                "dgspace CLI catalog — auto-generated queries validated by P-OPT");
        assertThat(draft.cases()).isNotEmpty();
    }

    private static void writeDraft(String fileName, EvalDataset draft, String comment) throws Exception {
        String yaml = GoldenBatchExporter.toFullGoldenYaml(draft, comment);
        Path out = Path.of("target", fileName);
        Files.createDirectories(out.getParent());
        Files.writeString(out, yaml);
        System.out.println("Draft stats " + fileName + ": " + GoldenBatchExporter.summarize(draft));
        System.out.println("Saved " + out.toAbsolutePath());
    }
}
