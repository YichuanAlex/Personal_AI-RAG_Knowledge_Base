package com.winning.ihs.agentic.modules.knowledge;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeManagementServiceTest {

    @Test
    void buildApiEndpointAppendsV1WhenBaseUrlOmitsVersion() {
        assertThat(KnowledgeManagementService.buildApiEndpoint("https://api.siliconflow.cn", "embeddings"))
                .isEqualTo("https://api.siliconflow.cn/v1/embeddings");
    }

    @Test
    void buildApiEndpointDoesNotDuplicateV1() {
        assertThat(KnowledgeManagementService.buildApiEndpoint("https://api.siliconflow.cn/v1/", "rerank"))
                .isEqualTo("https://api.siliconflow.cn/v1/rerank");
    }

    @Test
    void normalizeSiliconFlowBgeModelAddsNamespace() {
        assertThat(KnowledgeManagementService.normalizeSiliconFlowModel("bge-m3", "BAAI/bge-m3"))
                .isEqualTo("BAAI/bge-m3");
    }

    @Test
    void sanitizeDiagnosticMasksBearerTokens() {
        assertThat(KnowledgeManagementService.sanitizeDiagnostic("Authorization: Bearer sk-abcdefghijklmnopqrstuvwxyz"))
                .doesNotContain("sk-abcdefghijklmnopqrstuvwxyz")
                .contains("Bearer sk-a****wxyz");
    }
}
