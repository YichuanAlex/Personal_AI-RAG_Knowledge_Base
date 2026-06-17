package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import static org.assertj.core.api.Assertions.assertThat;

@Disabled("依赖 dgSpace 环境")
class WinexScriptsLexiconIndexTest {

    @Test
    @EnabledIf("com.winning.ihs.agentrt.find.bench.RestLexiconGeneratorTest#winexScriptsPresent")
    void indexesApiPathComments() throws Exception {
        var lexicon = WinexScriptsLexiconIndex.build(WinexScriptsLexiconIndex.resolveDefaultRoot());
        assertThat(lexicon.sourceFiles()).isGreaterThan(50);
        assertThat(lexicon.phraseCooc()).isNotEmpty();
        assertThat(lexicon.phraseCooc().get("查询临床的所有科室信息"))
                .containsKeys("enc_dept", "app_encounter_mdm");
    }
}
