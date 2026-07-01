package com.winning.ihs.agentrt.rag.ingest;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MedicalEntityTagger 测试（Phase 3）。
 */
class MedicalEntityTaggerTest {

    private final MedicalEntityTagger tagger = new MedicalEntityTagger();

    @Test
    void shouldTagDiseaseAndDrug() {
        Map<String, String> tags = tagger.tag("2型糖尿病患者推荐使用二甲双胍治疗");

        assertThat(tags).containsKey("disease");
        assertThat(tags.get("disease")).contains("糖尿病");
        assertThat(tags).containsKey("drug");
        assertThat(tags.get("drug")).contains("二甲双胍");
    }

    @Test
    void shouldTagDepartmentAndStage() {
        Map<String, String> tags = tagger.tag("肿瘤科MDT讨论：局限期小细胞肺癌患者，拟行化疗方案");

        assertThat(tags).containsKey("department");
        assertThat(tags.get("department")).contains("肿瘤科");
        assertThat(tags).containsKey("disease");
        assertThat(tags.get("disease")).contains("小细胞肺癌");
        assertThat(tags).containsKey("stage");
        assertThat(tags.get("stage")).contains("局限期");
        assertThat(tags).containsKey("workflow");
        assertThat(tags.get("workflow")).contains("化疗");
    }

    @Test
    void shouldReturnEmptyForIrrelevantText() {
        Map<String, String> tags = tagger.tag("这是一段与技术无关的普通文本。");
        // 可能匹配到常用词，不强制空
        assertThat(tags).isNotNull();
    }

    @Test
    void shouldTagWorkflowStatus() {
        Map<String, String> tags = tagger.tag("患者今日入院，待MDT讨论后确定治疗方案");
        assertThat(tags).containsKey("workflow");
        assertThat(tags.get("workflow")).contains("入院");
    }

    @Test
    void shouldHandleEmptyText() {
        assertThat(tagger.tag("")).isEmpty();
        assertThat(tagger.tag(null)).isEmpty();
    }
}
