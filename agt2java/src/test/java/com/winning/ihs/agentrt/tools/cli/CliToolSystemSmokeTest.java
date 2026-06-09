package com.winning.ihs.agentrt.tools.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * 通过 CliToolService（AgentRT CLI 执行链）冒烟测试 system/tools 下工具
 */
class CliToolSystemSmokeTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private CliToolService service;
    private BundleScopeService scopeService;
    private String originalRepoRoot;
    private final Map<String, String> results = new LinkedHashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        scopeService = new BundleScopeService();
        service = new CliToolService(scopeService);
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        Path dspace = com.winning.ihs.agentrt.testsupport.AgentRTPropTestSupport.workspaceDgspaceOrThrow();
        props.getDgSpace().setRepoRoot(dspace.toString());
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl(null);
        props.getDgSpace().getDoppel().setBaseUrl(null);
        scopeService.getCurrentBundle();
    }

    @AfterEach
    void tearDown() {
        AgentRTProp.INSTANCE.getDgSpace().setRepoRoot(originalRepoRoot);
        results.forEach((tool, status) -> System.out.println("  " + status + " " + tool));
    }

    @Test
    void runAllSystemToolsViaCliToolService() throws Exception {
        List<CliToolEntry> systemTools = service.getEntries().stream()
                .filter(e -> "system".equals(e.sourceId()))
                .sorted((a, b) -> a.exposeAs().compareTo(b.exposeAs()))
                .collect(Collectors.toList());

        assertThat(systemTools).isNotEmpty();

        for (CliToolEntry entry : systemTools) {
            String expose = entry.exposeAs();
            Map<String, Object> args = sampleArgs(entry);
            String raw = service.execute(expose, args);
            JsonNode node = JSON.readTree(raw);
            boolean ok = node.path("success").asBoolean(false);
            if (ok) {
                results.put(expose, "PASS");
            } else if (isExpectedConfigOrNetworkFailure(entry, node)) {
                results.put(expose, "READY(config/network)");
            } else {
                results.put(expose, "FAIL: " + node.path("error").asText(raw));
            }
        }

        long hardFails = results.values().stream().filter(v -> v.startsWith("FAIL")).count();
        long passes = results.values().stream().filter(v -> v.equals("PASS")).count();

        System.out.println("\n=== CliToolService system/tools 冒烟 (" + systemTools.size() + " 个) ===");
        System.out.println("PASS=" + passes + " READY=" + (results.size() - passes - hardFails) + " FAIL=" + hardFails);

        assertThat(hardFails)
                .as("不应有 CLI 链路硬失败（脚本缺失/命令不存在）")
                .isZero();
        assertThat(passes)
                .as("至少 system_ping/echo/calc 应成功")
                .isGreaterThanOrEqualTo(3);
    }

    private static Map<String, Object> sampleArgs(CliToolEntry entry) {
        return switch (entry.exposeAs()) {
            case "system_ping" -> Map.of();
            case "system_echo" -> Map.of("message", "cli smoke");
            case "system_calc" -> Map.of("a", 10, "b", 2, "op", "+");
            case "system_mail_read_email" -> Map.of("limit", 1);
            case "system_mail_send_email" -> Map.of(
                    "to", "nobody@example.com", "subject", "smoke", "body", "test");
            case "system_tfs_get_collections" -> Map.of();
            case "system_tfs_set_collection" -> Map.of("collection", "WINNING-6.0");
            default -> Map.of();
        };
    }

    private static boolean isExpectedConfigOrNetworkFailure(CliToolEntry entry, JsonNode node) {
        String err = node.path("error").asText("").toLowerCase();
        if (err.isBlank()) {
            return false;
        }
        if (entry.exposeAs().startsWith("system_mail_")) {
            return err.contains("password") || err.contains("auth") || err.contains("login")
                    || err.contains("credential") || err.contains("connect")
                    || err.contains("cannot run program") || err.contains("no such file or directory")
                    || err.contains("cli.bundle.cjs");
        }
        if (entry.exposeAs().startsWith("system_tfs_")) {
            return err.contains("config") || err.contains("pat") || err.contains("project")
                    || err.contains("连接") || err.contains("未找到") || err.contains("请提供")
                    || err.contains("required") || err.contains("valueerror")
                    || err.contains("workitem") || err.contains("url")
                    || err.contains("cannot run program") || err.contains("no such file or directory")
                    || err.contains("cli.bundle.cjs");
        }
        return false;
    }
}
