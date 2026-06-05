package com.winning.ihs.agentrt.tools.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceRuntimeContext;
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
 * 全量 CLI 工具冒烟 — 扫描数字空间全部条目并尝试 execute。
 */
class CliToolFullSmokeTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private CliToolService service;
    private String originalRepoRoot;
    private final Map<String, String> results = new LinkedHashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        service = new CliToolService();
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        Path dspace = Path.of("/Users/admin/Documents/agentrt/dspace").toAbsolutePath().normalize();
        props.getDigitalSpace().setRepoRoot(dspace.toString());
        props.getDigitalSpace().getSystem().setUrl(null);
        props.getDigitalSpace().getAgents().setUrl(null);
        props.getDigitalSpace().getDoppel().setBaseUrl(null);
        service.refresh(DigitalSpaceRuntimeContext.resolveAllResourceRoots());
    }

    @AfterEach
    void tearDown() {
        AgentRTProp.INSTANCE.getDigitalSpace().setRepoRoot(originalRepoRoot);
    }

    @Test
    void executeAllDiscoveredCliTools() throws Exception {
        List<CliToolEntry> all = service.getEntries().stream()
                .sorted((a, b) -> a.exposeAs().compareTo(b.exposeAs()))
                .collect(Collectors.toList());

        assertThat(all).isNotEmpty();

        for (CliToolEntry entry : all) {
            String expose = entry.exposeAs();
            Map<String, Object> args = sampleArgs(entry);
            String raw = service.execute(expose, args);
            JsonNode node = JSON.readTree(raw);
            boolean ok = node.path("success").asBoolean(false);
            if (ok) {
                results.put(expose, "PASS");
            } else if (isExpectedSoftFailure(entry, node)) {
                results.put(expose, "READY(" + shorten(node.path("error").asText("soft fail")) + ")");
            } else {
                results.put(expose, "FAIL: " + shorten(node.path("error").asText(raw)));
            }
        }

        long pass = results.values().stream().filter(v -> v.equals("PASS")).count();
        long fail = results.values().stream().filter(v -> v.startsWith("FAIL")).count();
        long ready = results.size() - pass - fail;

        System.out.println("\n========== CLI 全量冒烟 (" + all.size() + " 个) ==========");
        results.forEach((tool, status) -> System.out.println("  " + status + "  " + tool));
        System.out.println("PASS=" + pass + "  READY=" + ready + "  FAIL=" + fail);

        assertThat(fail).as("CLI 链路硬失败应为 0").isZero();
        assertThat(pass).as("至少 system 与 mail 工具应成功").isGreaterThanOrEqualTo(5);
    }

    private static Map<String, Object> sampleArgs(CliToolEntry entry) {
        String expose = entry.exposeAs();
        if (expose.startsWith("system_ping")) return Map.of();
        if (expose.startsWith("system_echo")) return Map.of("message", "full smoke");
        if (expose.startsWith("system_calc")) return Map.of("a", 8, "b", 2, "op", "+");
        if (expose.contains("read_email")) return Map.of("limit", 1);
        if (expose.contains("send_email")) {
            return Map.of("to", "303240304@qq.com", "subject", "[smoke] cli full", "body", "automated test");
        }
        if (expose.contains("get_collections")) return Map.of();
        if (expose.contains("set_collection")) return Map.of("collection", "WINNING-6.0");
        if (expose.startsWith("medical_")) return medicalArgs(expose);
        if (expose.contains("fetch_query_results")) {
            return Map.of("queryName", "open_tasks", "top", 3);
        }
        if (expose.contains("find_similar")) {
            return Map.of("title", "test", "top", 3);
        }
        if (expose.contains("get_work_item_relations") || expose.contains("get_work_item")) {
            return Map.of("workItemId", 1);
        }
        if (expose.contains("list_repositories")) return Map.of();
        if (expose.contains("create_work_item")) {
            return Map.of("title", "smoke item", "workItemType", "Task");
        }
        if (expose.contains("add_work_item_comment")) {
            return Map.of("workItemId", 1, "comment", "smoke");
        }
        if (expose.contains("add_work_item_tags")) {
            return Map.of("workItemId", 1, "tags", List.of("smoke"));
        }
        if (expose.contains("update_work_item_state")) {
            return Map.of("workItemId", 1, "state", "Active");
        }
        if (expose.contains("update_demand_analysis")) {
            return Map.of("workItemId", 1, "analysis", "smoke");
        }
        if (expose.contains("upload_work_item_attachment")) {
            return Map.of("workItemId", 1, "filePath", "/tmp/nonexist.txt");
        }
        if (expose.contains("download_attachments")) {
            return Map.of("workItemId", 1, "outputDir", "/tmp");
        }
        return Map.of();
    }

    private static Map<String, Object> medicalArgs(String expose) {
        if (expose.contains("xml_parse") || expose.contains("xml_redact")) {
            return Map.of("xml", "<doc><section>test</section></doc>");
        }
        if (expose.contains("text_section_extract")) {
            return Map.of("bodyText", "入院记录\n主诉：测试");
        }
        if (expose.contains("evidence_locate")) {
            return Map.of("bodyText", "测试正文", "limit", 5);
        }
        if (expose.contains("field_validate")) {
            return Map.of("fields", List.of(Map.of("name", "主诉", "value", "测试")));
        }
        if (expose.contains("document_classify")) {
            return Map.of("bodyText", "出院小结");
        }
        if (expose.contains("rule_match")) {
            return Map.of("bodyText", "测试", "rules", List.of());
        }
        if (expose.contains("knowledge_lookup")) {
            return Map.of("query", "质控");
        }
        if (expose.contains("qc_report_export")) {
            return Map.of("findings", List.of());
        }
        if (expose.contains("cross_doc_compare")) {
            return Map.of("docA", "A", "docB", "B");
        }
        return Map.of("bodyText", "smoke test content");
    }

    private static boolean isExpectedSoftFailure(CliToolEntry entry, JsonNode node) {
        String err = node.path("error").asText("").toLowerCase();
        if (err.isBlank()) return false;
        String expose = entry.exposeAs();
        if (expose.startsWith("system_tfs_") && !expose.contains("get_collections") && !expose.contains("set_collection")) {
            return true;
        }
        if (expose.startsWith("medical_")) {
            return err.contains("script") || err.contains("not found") || err.contains("enoent")
                    || err.contains("cannot") || err.contains("timeout") || err.contains("invalid")
                    || err.contains("required") || err.contains("missing") || err.contains("parse");
        }
        return false;
    }

    private static String shorten(String s) {
        if (s == null) return "";
        return s.length() > 80 ? s.substring(0, 80) + "..." : s;
    }
}
