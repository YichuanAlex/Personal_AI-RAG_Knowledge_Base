package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Disabled("依赖 dgSpace 环境")
class RestLexiconGeneratorTest {

    @Test
    @EnabledIf("com.winning.ihs.agentrt.find.bench.ProductionCatalogBench#isDgspacePresent")
    void generatesCatalogScaleLexiconFromDgspace() throws Exception {
        Path restRoot = ProductionCatalogBench.DSPACE_REST;
        RestLexiconGenerator.LexiconSnapshot snap = RestLexiconGenerator.generate(restRoot);

        assertThat(snap.operationCount()).isGreaterThan(30_000);
        assertThat(snap.phrases()).containsKey("科室列表");
        assertThat(snap.phrases().get("科室列表")).contains("admin_department_tree");
        assertThat(snap.tokens()).containsKey("查询");
        assertThat(snap.phrases().size()).isGreaterThan(400);
        assertThat(snap.tokens().size()).isGreaterThan(300);
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.find.bench.RestLexiconGeneratorTest#winexScriptsPresent")
    void enrichesLexiconFromWinexScripts() throws Exception {
        Path scripts = WinexScriptsLexiconIndex.resolveDefaultRoot();
        WinexScriptsLexiconIndex.ScriptsLexicon scriptsLexicon = WinexScriptsLexiconIndex.build(scripts);

        assertThat(scriptsLexicon.sourceFiles()).isGreaterThan(100);
        assertThat(scriptsLexicon.phraseCooc()).containsKey("查询临床的所有科室信息");

        RestLexiconGenerator.LexiconSnapshot snap = RestLexiconGenerator.generate(
                ProductionCatalogBench.DSPACE_REST, scripts);
        assertThat(snap.scriptsSourceFiles()).isGreaterThan(100);
        assertThat(snap.phrases().get("查询临床的所有科室信息"))
                .contains("enc_dept");
    }

    @Test
    void classpathRestYamlMatchesGeneratorScale() {
        var dict = com.winning.ihs.agentrt.find.engine.FinderLexicon.REST.load();
        assertThat(dict.expandPhrases("查询科室列表")).isNotEmpty();
        assertThat(dict.expandToken("科室")).isNotEmpty();
        assertThat(dict.phrasesSorted().size()).isGreaterThan(400);
        assertThat(dict.tokenSynonyms().size()).isGreaterThan(300);
    }

    static boolean winexScriptsPresent() {
        Path root = WinexScriptsLexiconIndex.resolveDefaultRoot();
        return root != null && java.nio.file.Files.isDirectory(root);
    }
}
