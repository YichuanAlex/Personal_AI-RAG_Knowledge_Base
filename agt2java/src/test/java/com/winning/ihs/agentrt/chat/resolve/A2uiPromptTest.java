package com.winning.ihs.agentrt.chat.resolve;

import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.A2uiPolicy;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.a2ui.A2uiCatalogResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiPromptTest {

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
    void channelRulesAlwaysPresent() {
        List<String> segments = A2uiPrompt.instructions(null);
        assertThat(segments).hasSize(1);
        assertThat(segments.get(0)).contains("<a2ui-channel-rules>");
        assertThat(segments.get(0)).contains("await_surface");
        assertThat(segments.get(0)).contains("display_surface");
    }

    @Test
    void channelRulesZhWhenLanguageIsChinese() {
        AgentRTProp.INSTANCE.setLanguage("ZH");
        String rules = A2uiPrompt.channelRules();
        assertThat(rules).contains("你有三个可产出表单");
        assertThat(rules).contains("await_surface");
    }

    @Test
    void formCatalogListsVisibleTemplatesWithModeSplit() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setLanguage("en");
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path blocking = tempDir.resolve("dspace/system/a2ui/blocking_form.json");
        Files.createDirectories(blocking.getParent());
        Files.writeString(blocking, """
                {
                  "formId": "1.资格审核单",
                  "surfaceId": "qualification_review",
                  "catalogMeta": {
                    "mode": "blocking",
                    "description": "资格审核",
                    "keywords": ["审核", "资格"],
                    "stage": "申请"
                  },
                  "components": [],
                  "data": {}
                }
                """);

        Path display = tempDir.resolve("dspace/system/a2ui/display_form.json");
        Files.writeString(display, """
                {
                  "formId": "8.门诊记录",
                  "surfaceId": "outpatient_records",
                  "catalogMeta": {
                    "mode": "display",
                    "description": "门诊记录展示",
                    "keywords": ["门诊"],
                    "stage": "诊疗"
                  },
                  "components": [],
                  "data": {}
                }
                """);

        RuntimeAssetsLoader.loadMergedForCurrentRequest();

        AgentInfo agent = new AgentInfo();
        agent.setName("test-agent");

        String catalog = A2uiPrompt.formCatalog(agent);
        assertThat(catalog).contains("<a2ui-form-catalog>");
        assertThat(catalog).contains("=== Blocking forms (use await_surface) ===");
        assertThat(catalog).contains("=== Display forms (use display_surface) ===");
        assertThat(catalog).contains("formId=\"1.资格审核单\" surfaceId=\"qualification_review\" (mode: blocking)");
        assertThat(catalog).contains("适用：资格审核");
        assertThat(catalog).contains("关键词：审核、资格");
        assertThat(catalog).contains("formId=\"8.门诊记录\" surfaceId=\"outpatient_records\" (mode: display)");
        assertThat(catalog).contains("适用：门诊记录展示");

        List<String> segments = A2uiPrompt.instructions(agent);
        assertThat(segments).hasSize(2);
        assertThat(segments.get(1)).isEqualTo(catalog);
    }

    @Test
    void formCatalogUsesChineseHeadersWhenLanguageIsZh() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setLanguage("zh");
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path form = tempDir.resolve("dspace/system/a2ui/zh_form.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {
                  "formId": "zh_form",
                  "surfaceId": "zh_form",
                  "catalogMeta": { "mode": "blocking", "description": "测试" },
                  "components": [],
                  "data": {}
                }
                """);

        RuntimeAssetsLoader.loadMergedForCurrentRequest();
        AgentInfo agent = new AgentInfo();
        agent.setName("test-agent");

        String catalog = A2uiPrompt.formCatalog(agent);
        assertThat(catalog).contains("=== 阻塞表单（使用 await_surface）===");
        assertThat(catalog).contains("阻塞表单用法");
    }

    @Test
    void formCatalogRespectsAgentDenyPolicy() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setLanguage("en");
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path form = tempDir.resolve("dspace/system/a2ui/hidden_form.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {
                  "formId": "hidden_form",
                  "surfaceId": "hidden_form",
                  "catalogMeta": { "mode": "blocking", "description": "hidden" },
                  "components": [],
                  "data": {}
                }
                """);

        RuntimeAssetsLoader.loadMergedForCurrentRequest();

        AgentInfo agent = new AgentInfo();
        agent.setName("restricted-agent");
        agent.setA2ui(A2uiPolicy.builder().deny(List.of("hidden_form")).build());

        assertThat(A2uiCatalogResolver.listFormIdsForAgent(agent)).doesNotContain("hidden_form");
        assertThat(A2uiPrompt.formCatalog(agent)).isEmpty();

        List<String> segments = A2uiPrompt.instructions(agent);
        assertThat(segments).hasSize(1);
        assertThat(segments.get(0)).contains("<a2ui-channel-rules>");
    }
}
