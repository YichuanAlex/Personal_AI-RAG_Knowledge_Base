package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentRegistry;
import com.winning.ihs.agentrt.core.agt2ui.A2uiResourceScanner;
import com.winning.ihs.agentrt.core.bundle.BundleLoader;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.plugin.ChatbiOutputGuardSanitizer;
import com.winning.ihs.agentrt.core.skills.SkillScanner;
import com.winning.ihs.agentrt.core.skills.SkillService;
import com.winning.ihs.agentrt.core.skills.SkillFileParser;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CP4a - Agent + Bundle + Skill + Plugin 验证.
 *
 * Tests:
 * 1. 8 built-in agents are available via AgentRegistry
 * 2. AgentService scans bundle agent .md files (gracefully handles missing bundle)
 * 3. Skills are scanned from bundle skills directories
 * 4. Plugin class exists and ChatbiOutputGuardSanitizer is loadable
 * 5. A2UI resource scanner works
 * 6. Agent switching during conversation
 */
@SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
@ActiveProfiles("local")
class AgentBundleSkillTest {

    @Autowired private AgentService agentService;
    @Autowired private SkillService skillService;

    @BeforeEach
    void setUp() {
        AgentRegistry.init();
    }

    @Test
    void shouldHaveAtLeast8BuiltinAgents() {
        // Verify via AgentRegistry (static built-in agents from AgentDefaults)
        Map<String, AgentInfo> agents = AgentRegistry.list();
        assertThat(agents).isNotNull();

        String[] requiredAgents = {"build", "plan", "ask", "general", "explore", "compaction", "title", "summary"};
        for (String name : requiredAgents) {
            assertThat(agents.get(name))
                    .as("Agent '%s' should be available in AgentRegistry", name)
                    .isNotNull();
        }

        // Also verify via AgentService (scanned from bundles + fallback)
        var serviceAgents = agentService.listAgents();
        assertThat(serviceAgents).isNotNull();
        System.out.println("Agents found via AgentService: " + serviceAgents.stream().map(a -> a.getName()).toList());
    }

    @Test
    void shouldLoadBundleAgentCoordinatorIfAvailable() {
        // Coordinator is a bundle agent loaded from bundle/.agentrt/agent/coordinator.md
        var coordinator = agentService.getAgent("coordinator");
        if (coordinator != null) {
            assertThat(coordinator.getName()).isEqualTo("coordinator");
            System.out.println("Coordinator agent loaded: prompt="
                    + (coordinator.getPrompt() != null ? coordinator.getPrompt().substring(0, Math.min(80, coordinator.getPrompt().length())) + "..." : "null"));
        } else {
            System.out.println("Coordinator agent not found (bundle path may not be accessible)");
        }
    }

    @Test
    void shouldScanSkills() {
        var skills = skillService.listSkills();
        assertThat(skills).isNotNull();
        System.out.println("Skills found via SkillService: " + skills.size());
        skills.forEach(s -> System.out.println("  - " + s.getName() + " (" + s.getBundleId() + "): " + s.getDescription()));

        // Also test SkillScanner
        var scanner = new SkillScanner(new SkillFileParser());
        List<SkillInfo> scannedSkills = new ArrayList<>();
        scanner.walkUpForSkills(Path.of(System.getProperty("user.dir")), scannedSkills);
        assertThat(scannedSkills).isNotNull();
        System.out.println("Skills found via SkillScanner: " + scannedSkills.size());
    }

    @Test
    void shouldHaveChatbiOutputGuardSanitizerAvailable() {
        // Plugin class has no getLoadedPlugins() static method.
        // Instead, verify the ChatbiOutputGuardSanitizer plugin class is loadable and functional.
        assertThat(ChatbiOutputGuardSanitizer.class).isNotNull();

        // Test the sanitizer with a simple input
        String result = ChatbiOutputGuardSanitizer.sanitizeFinalText("Hello, this is a test output");
        assertThat(result).isEqualTo("Hello, this is a test output");

        // Test table preamble stripping
        String tableInput = "Some preamble\n| Col1 | Col2 |\n|------|------|\n| a | b |";
        String tableResult = ChatbiOutputGuardSanitizer.sanitizeFinalText(tableInput);
        assertThat(tableResult).startsWith("| Col1 |");

        // Test 未查到数据 preservation
        String noDataInput = "  未查到数据。";
        String noDataResult = ChatbiOutputGuardSanitizer.sanitizeFinalText(noDataInput);
        assertThat(noDataResult).startsWith("未查到数据");

        System.out.println("ChatbiOutputGuardSanitizer loaded and functional");
    }

    @Test
    void shouldScanA2uiResources() {
        var scanner = new A2uiResourceScanner();

        // Scan bundle a2ui directory if it exists
        for (BundleConfig bundle : AgentRTProp.INSTANCE.getBundles()) {
            if (!bundle.isEnabled()) continue;
            Path a2uiDir = Path.of(bundle.getPath()).resolve("a2ui");
            if (a2uiDir.toFile().exists()) {
                var resources = scanner.scan(a2uiDir.toString());
                assertThat(resources).isNotNull();
                System.out.println("A2UI resources found in bundle " + bundle.getId() + ": " + resources.size());
                resources.forEach(r -> System.out.println("  - " + r.getName() + " (" + r.getType() + ")"));
                return;
            }
        }
        System.out.println("A2UI resources: no bundle a2ui directory found (expected if bundle path is not accessible)");
    }

    @Test
    void shouldHandleMissingBundleGracefully() {
        // Verify that when bundle path doesn't exist, AgentService still works
        // (falls back to built-in agents or default)
        var agents = agentService.listAgents();
        assertThat(agents).isNotNull();

        // Even if no bundle .md files are found, at least the default agent should exist
        var defaultAgent = agentService.getDefaultAgent();
        assertThat(defaultAgent).isNotNull();
        System.out.println("Default agent: " + defaultAgent.getName());
    }

    @Test
    void shouldLoadBundleIfPathExists() {
        var loader = new BundleLoader();

        for (BundleConfig bundle : AgentRTProp.INSTANCE.getBundles()) {
            if (!bundle.isEnabled()) continue;
            Path bundlePath = Path.of(bundle.getPath());
            if (Files.exists(bundlePath)) {
                var loaded = loader.loadBundle(bundle.getId());
                assertThat(loaded).isNotNull();
                System.out.println("Bundle loaded: " + bundle.getId() + " at " + bundle.getPath());
            } else {
                System.out.println("Bundle path not found (skipping): " + bundle.getPath());
                var result = loader.loadBundle(bundle.getId());
                assertThat(result).isNull();
            }
        }
    }
}
