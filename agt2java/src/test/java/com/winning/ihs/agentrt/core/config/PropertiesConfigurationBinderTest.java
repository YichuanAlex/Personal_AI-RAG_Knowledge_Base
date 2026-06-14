package com.winning.ihs.agentrt.core.config;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class PropertiesConfigurationBinderTest {

    @Test
    void bindsDgspaceFromAgentrtPrefix() {
        var env = new MockEnvironment()
                .withProperty("agentrt.dgspace.repo-root", "/tmp/dgspace")
                .withProperty("agentrt.dgspace.sync.git-enabled", "false");
        AgentRTProp props = AgentRTPropTestSupport.newEmpty();
        PropertiesConfigurationBinder.bind(env, props);
        assertThat(props.getDgSpace().getRepoRoot()).isEqualTo("/tmp/dgspace");
        assertThat(props.getDgSpace().getSync().isGitEnabled()).isFalse();
    }

    @Test
    void rootDirMapsFromKebabCaseProperty() {
        var env = new MockEnvironment()
                .withProperty("agentrt.root-dir", "/data/custom-run");
        AgentRTProp props = AgentRTPropTestSupport.newEmpty();
        PropertiesConfigurationBinder.bind(env, props);
        assertThat(props.getRootDir()).isEqualTo("/data/custom-run");
    }

    @Test
    void resolvesDashScopePlaceholderFromEnvironmentWhenLoadingClasspathDefaults() {
        var env = new MockEnvironment();
        env.setProperty("DASHSCOPE_API_KEY", "sk-test-from-env");
        AgentRTProp props = AgentRTPropTestSupport.newEmpty();
        PropertiesConfigurationBinder.bind(env, props);
        assertThat(props.getProvider().get("wxp-dashscope").getOptions().get("apiKey"))
                .isEqualTo("sk-test-from-env");
    }

    @Test
    void bindsLanguageFromKebabCaseProperty() {
        var env = new MockEnvironment().withProperty("agentrt.language", "ZH");
        AgentRTProp props = AgentRTPropTestSupport.newEmpty();
        PropertiesConfigurationBinder.bind(env, props);
        assertThat(props.getLanguage()).isEqualTo("zh");
        assertThat(props.isZh()).isTrue();
    }

    @Test
    void bindsEnabledProvidersFromClasspathDefaultsWhenEnvHasNoAgentrtKeys() {
        AgentRTProp props = AgentRTPropTestSupport.newEmpty();
        PropertiesConfigurationBinder.bind(new MockEnvironment(), props);
        assertThat(props.getEnabledProviders()).contains("wxp-dashscope");
        assertThat(props.getDefaultAgent()).isEqualTo("build");
        assertThat(props.getProvider()).containsKey("wxp-dashscope");
    }

    @Test
    void bindsProviderIdWithHyphens() {
        var env = new MockEnvironment()
                .withProperty("agentrt.enabled-providers", "wxp-dashscope")
                .withProperty("agentrt.provider.wxp-dashscope.name", "DashScope")
                .withProperty("agentrt.provider.wxp-dashscope.options.base-url", "https://example.com");
        AgentRTProp props = AgentRTPropTestSupport.newEmpty();
        PropertiesConfigurationBinder.bind(env, props);
        assertThat(props.getEnabledProviders()).containsExactly("wxp-dashscope");
        assertThat(props.getProvider()).containsKey("wxp-dashscope");
        assertThat(props.getProvider().get("wxp-dashscope").getName()).isEqualTo("DashScope");
        assertThat(props.getProvider().get("wxp-dashscope").getOptions().get("base_url"))
                .isEqualTo("https://example.com");
    }

    @Test
    void bindsCompactionKebabSections() {
        // 回归：kebab 段名（auto-compact / tool-budget / memory-flush）此前整段静默丢失，
        // 导致 auto-compact-buffer 配置无效 → threshold 钳 0 → 每轮误判溢出（压缩风暴）
        var env = new MockEnvironment()
                .withProperty("agentrt.compaction.auto-compact.auto-compact-buffer", "0")
                .withProperty("agentrt.compaction.auto-compact.tail-protection", "9")
                .withProperty("agentrt.compaction.tool-budget.max-result-chars", "12345")
                .withProperty("agentrt.compaction.memory-flush.enabled", "true")
                .withProperty("agentrt.compaction.overflow.pre-check-ratio", "0.5");
        AgentRTProp props = AgentRTPropTestSupport.newEmpty();
        PropertiesConfigurationBinder.bind(env, props);
        assertThat(props.getCompaction().getAutoCompact().getAutoCompactBuffer()).isEqualTo(0);
        assertThat(props.getCompaction().getAutoCompact().getTailProtection()).isEqualTo(9);
        assertThat(props.getCompaction().getToolBudget().getMaxResultChars()).isEqualTo(12345);
        assertThat(props.getCompaction().getMemoryFlush().isEnabled()).isTrue();
        assertThat(props.getCompaction().getOverflow().getPreCheckRatio()).isEqualTo(0.5);
    }

    @Test
    void bundlesKeyDoesNotPopulateBundleList() {
        var env = new MockEnvironment()
                .withProperty("agentrt.bundles[0].name", "legacy-bundle");
        AgentRTProp props = AgentRTPropTestSupport.newEmpty();
        PropertiesConfigurationBinder.bind(env, props);
        assertThat(props.getBundles()).isEmpty();
    }

    @Test
    void bindsProviderModelIdWithDotsInKey() {
        var env = new MockEnvironment()
                .withProperty("agentrt.enabled-providers", "wxp-dashscope")
                .withProperty("agentrt.provider.wxp-dashscope.models.glm-5.1.id", "glm-5.1")
                .withProperty("agentrt.provider.wxp-dashscope.models.glm-5.1.name", "GLM5.1")
                .withProperty("agentrt.provider.wxp-dashscope.models.qwen3.6-plus.id", "qwen3.6-plus");
        AgentRTProp props = AgentRTPropTestSupport.newEmpty();
        PropertiesConfigurationBinder.bind(env, props);
        var models = props.getProvider().get("wxp-dashscope").getModels();
        assertThat(models).containsKeys("glm-5.1", "qwen3.6-plus");
        assertThat(models.get("glm-5.1").getId()).isEqualTo("glm-5.1");
        assertThat(models.get("glm-5.1").getName()).isEqualTo("GLM5.1");
        assertThat(models.get("qwen3.6-plus").getId()).isEqualTo("qwen3.6-plus");
    }

    @Test
    void bindsMemoryScheduleLongTermEnabledFromKebabCaseKey() {
        var env = new MockEnvironment()
                .withProperty("agentrt.memory.schedule.long-term.enabled", "false")
                .withProperty("agentrt.memory.schedule.daily.enabled", "false");
        AgentRTProp props = AgentRTPropTestSupport.newEmpty();
        PropertiesConfigurationBinder.bind(env, props);
        assertThat(props.getMemory().getSchedule().getLongTerm().isEnabled()).isFalse();
        assertThat(props.getMemory().getSchedule().getDaily().isEnabled()).isFalse();
    }

    @Test
    void bindsProviderModelIdWithBracketNotation() {
        var env = new MockEnvironment()
                .withProperty("agentrt.enabled-providers", "wxp-dashscope")
                .withProperty("agentrt.provider.wxp-dashscope.models[glm-5.1].id", "glm-5.1");
        AgentRTProp props = AgentRTPropTestSupport.newEmpty();
        PropertiesConfigurationBinder.bind(env, props);
        assertThat(props.getProvider().get("wxp-dashscope").getModels().get("glm-5.1").getId())
                .isEqualTo("glm-5.1");
    }
}
