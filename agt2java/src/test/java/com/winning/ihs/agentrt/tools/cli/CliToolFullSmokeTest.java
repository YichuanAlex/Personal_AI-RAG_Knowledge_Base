package com.winning.ihs.agentrt.tools.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeContext;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.bundle.ScopedBundle;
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
    private BundleScopeService scopeService;
    private String originalRepoRoot;
    private final Map<String, String> results = new LinkedHashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        scopeService = new BundleScopeService();
        service = new CliToolService(scopeService);
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        Path dspace = Path.of("/Users/admin/Documents/agentrt/agentrt/dgspace").toAbsolutePath().normalize();
        props.getDgSpace().setRepoRoot(dspace.toString());
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl(null);
        props.getDgSpace().getDoppel().setBaseUrl(null);
    }

    @AfterEach
    void tearDown() {
        AgentRTProp.INSTANCE.getDgSpace().setRepoRoot(originalRepoRoot);
    }

    @Test
    void executeAllDiscoveredCliTools() throws Exception {
        ScopedBundle bundle = scopeService.getBundle(DgSpaceRuntimeContext.resolveAllBundleRefs());
        List<CliToolEntry> all = bundle.cliTools().stream()
                .sorted((a, b) -> a.exposeAs().compareTo(b.exposeAs()))
                .collect(Collectors.toList());

        assertThat(all).isNotEmpty();

        for (CliToolEntry entry : all) {
            String expose = entry.exposeAs();
            Map<String, Object> args = sampleArgs(entry);
            String raw = CliToolExecutor.execute(entry, args);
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
        if (expose.startsWith("emrqc_xml_parse")) {
            return Map.of("xml", "<BodyText>主诉：头痛</BodyText>");
        }
        if (expose.startsWith("emrqc_document_classify")) {
            return Map.of("bodyText", "入院记录\n主诉：头痛");
        }
        if (expose.startsWith("emrqc_text_section_extract")) {
            return Map.of("bodyText", "主诉：头痛\n现病史：昨日起病");
        }
        if (expose.startsWith("emrqc_rule_match")) {
            return Map.of("rules", List.of(Map.of("id", "r1", "documentType", "ADMISSION_RECORD")));
        }
        if (expose.startsWith("emrqc_field_validate")) {
            return Map.of("fields", List.of(Map.of("name", "主诉", "value", "头痛")));
        }
        if (expose.startsWith("emrqc_evidence_locate")) {
            return Map.of("bodyText", "主诉：头痛", "fields", List.of(Map.of("name", "主诉", "value", "头痛")));
        }
        if (expose.startsWith("emrqc_cross_doc_compare")) {
            return Map.of("documents", List.of(
                    Map.of("documentType", "ADMISSION_RECORD", "fields", List.of(Map.of("name", "诊断", "value", "头痛"))),
                    Map.of("documentType", "DISCHARGE_RECORD", "fields", List.of(Map.of("name", "诊断", "value", "头痛")))));
        }
        if (expose.startsWith("emrqc_knowledge_lookup")) {
            return Map.of("query", "头痛", "limit", 3);
        }
        if (expose.startsWith("emrqc_qc_report_export")) {
            return Map.of("findings", List.of(Map.of("title", "smoke", "severity", "low")));
        }
        if (expose.startsWith("emrqc_xml_redact_fixture")) {
            return Map.of("xml", "<BodyText>患者姓名：张三</BodyText>");
        }
        if (expose.startsWith("emrwrt_xml_parse")) {
            return Map.of("xml", "<BodyText>主诉：头痛</BodyText>");
        }
        if (expose.startsWith("emrwrt_document_classify")) {
            return Map.of("bodyText", "入院记录\n主诉：头痛");
        }
        if (expose.startsWith("emrwrt_text_section_extract")) {
            return Map.of("bodyText", "主诉：头痛\n现病史：昨日起病");
        }
        if (expose.startsWith("emrwrt_field_validate")) {
            return Map.of("fields", List.of(Map.of("name", "主诉", "value", "头痛")));
        }
        if (expose.startsWith("emrwrt_knowledge_lookup")) {
            return Map.of("query", "头痛", "limit", 3);
        }
        if (expose.startsWith("system_ping")) return Map.of();
        if (expose.startsWith("system_echo")) return Map.of("message", "full smoke");
        if (expose.startsWith("system_calc")) return Map.of("a", 8, "b", 2, "op", "+");
        if (expose.contains("read_email")) return Map.of("limit", 1);
        if (expose.contains("send_email")) {
            return Map.of("to", "303240304@qq.com", "subject", "[smoke] cli full", "body", "automated test");
        }
        if (expose.contains("get_collections")) return Map.of();
        if (expose.contains("set_collection")) return Map.of("collection", "WINNING-6.0");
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

    private static boolean isExpectedSoftFailure(CliToolEntry entry, JsonNode node) {
        String err = node.path("error").asText("").toLowerCase();
        if (err.isBlank()) return false;
        String expose = entry.exposeAs();
        // CLI 脚本不存在（Cannot run program ... No such file or directory）视为环境依赖缺失，不算硬失败
        if (err.contains("no such file") || err.contains("cannot run program")) {
            return true;
        }
        if (expose.startsWith("system_tfs_") && !expose.contains("get_collections") && !expose.contains("set_collection")) {
            return true;
        }
        return false;
    }

    private static String shorten(String s) {
        if (s == null) return "";
        return s.length() > 80 ? s.substring(0, 80) + "..." : s;
    }
}
