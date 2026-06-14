package com.winning.ihs.agentrt.find.engine;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 验证 main/resources/finder 下全部生产词典可被 classpath 加载且可用 */
class FinderResourcesLoadTest {

    @Test
    void allFinderYamlFilesLoadWithContent() {
        for (FinderLexicon lexicon : FinderLexicon.values()) {
            L2SynonymDictionary dict = lexicon.load();
            assertThat(dict.phrasesSorted())
                    .as("%s phrases", lexicon.name())
                    .isNotEmpty();
            assertThat(dict.tokenSynonyms())
                    .as("%s tokens", lexicon.name())
                    .isNotEmpty();
        }
    }

    @Test
    void restYamlLoadsAtProductionScale() {
        L2SynonymDictionary rest = FinderLexicon.REST.load();
        assertThat(rest.phrasesSorted().size()).isGreaterThan(500);
        assertThat(rest.tokenSynonyms().size()).isGreaterThan(200);
        assertThat(rest.expandPhrases("科室列表")).contains("admin_department_tree");
    }

    @Test
    void eachLexiconExpanderWorksEndToEnd() {
        assertThat(FinderLexicon.REST.expander().expand("查科室", java.util.List.of("查", "科室")))
                .isNotEmpty();
        assertThat(FinderLexicon.MCP.expander().expand("查询A股日K线", java.util.List.of("查询", "a股")))
                .isNotEmpty();
        assertThat(FinderLexicon.TOOL.expander().expand("查询工作项", java.util.List.of("查询", "工作项")))
                .isNotEmpty();
        assertThat(FinderLexicon.SKILL.expander().expand("主线预测", java.util.List.of("主线", "预测")))
                .isNotEmpty();
    }
}
