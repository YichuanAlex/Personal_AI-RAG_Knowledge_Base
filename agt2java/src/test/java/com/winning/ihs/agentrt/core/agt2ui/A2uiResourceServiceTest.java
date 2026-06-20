package com.winning.ihs.agentrt.core.agt2ui;

import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.A2uiPolicy;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiResourceServiceTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private String originalSystemUrl;

    @BeforeEach
    void saveConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalSystemUrl = props.getDgSpace().getSystem().getUrl();
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl(null);
        props.getDgSpace().getDoppel().setBaseUrl(null);
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getDgSpace().getSystem().setUrl(originalSystemUrl);
    }

    @Test
    void indexesTemplatesSchemasAndExamples() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path a2uiRoot = tempDir.resolve("dspace/system/a2ui");
        Files.createDirectories(a2uiRoot.resolve("schemas"));
        Files.createDirectories(a2uiRoot.resolve("examples"));
        Files.writeString(a2uiRoot.resolve("schemas/form.schema.json"), "{\"type\":\"object\"}");
        Files.writeString(a2uiRoot.resolve("examples/demo.json"), "{\"demo\":true}");
        Files.writeString(a2uiRoot.resolve("catalog_form.json"), """
                {
                  "formId": "catalog_form",
                  "surfaceId": "catalog_form",
                  "catalogMeta": { "mode": "blocking", "description": "catalog test" },
                  "components": [],
                  "data": {}
                }
                """);

        RuntimeAssetsLoader.loadMergedForCurrentRequest();

        A2uiResourceIndex.Index index = A2uiResourceService.index();
        assertThat(index.templates()).hasSize(1);
        assertThat(index.schemas()).hasSize(1);
        assertThat(index.examples()).hasSize(1);
        assertThat(index.catalogMeta()).containsKey("catalog_form");

        Map<String, Object> summary = A2uiResourceService.toSummary(index);
        assertThat(summary.get("templatesCount")).isEqualTo(1);
        assertThat(summary.get("schemasCount")).isEqualTo(1);
        assertThat(summary.get("examplesCount")).isEqualTo(1);
    }

    @Test
    void filterIndexByAgentRemovesDeniedTemplates() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path a2uiRoot = tempDir.resolve("dspace/system/a2ui");
        Files.createDirectories(a2uiRoot);
        Files.writeString(a2uiRoot.resolve("allowed.json"), """
                {"formId":"allowed_form","surfaceId":"allowed_form","catalogMeta":{"mode":"blocking"},"components":[],"data":{}}
                """);
        Files.writeString(a2uiRoot.resolve("hidden_form.json"), """
                {"formId":"hidden_form","surfaceId":"hidden_form","catalogMeta":{"mode":"blocking"},"components":[],"data":{}}
                """);

        RuntimeAssetsLoader.loadMergedForCurrentRequest();

        AgentInfo agent = new AgentInfo();
        agent.setName("restricted-agent");
        agent.setA2ui(A2uiPolicy.builder().deny(List.of("hidden_form")).build());

        A2uiResourceIndex.Index filtered = A2uiResourceService.filterIndexByAgent(
                A2uiResourceService.index(), agent);
        assertThat(filtered.templates()).anyMatch(path -> path.endsWith("allowed.json"));
        assertThat(filtered.templates()).noneMatch(path -> path.endsWith("hidden_form.json"));
    }

    @Test
    void findTemplateByFormIdReturnsLookup() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path form = tempDir.resolve("dspace/system/a2ui/4.排班确认.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {
                  "formId": "4.排班确认",
                  "surfaceId": "schedule_confirm",
                  "catalogMeta": { "mode": "blocking" },
                  "components": [],
                  "data": {}
                }
                """);

        RuntimeAssetsLoader.loadMergedForCurrentRequest();

        A2uiResourceIndex.TemplateLookup lookup = A2uiResourceService.findTemplateByFormId(
                A2uiResourceService.index(), "4.排班确认");
        assertThat(lookup).isNotNull();
        assertThat(lookup.filepath()).endsWith("4.排班确认.json");
    }
}
