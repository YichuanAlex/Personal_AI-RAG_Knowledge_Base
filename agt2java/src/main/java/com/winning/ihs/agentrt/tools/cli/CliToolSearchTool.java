package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
    * CLI 工具搜索 — 工具数 ≥ cliSearchThreshold 时启用，对齐 mcp_search 渐进披露
 */
public class CliToolSearchTool {

    private static final Logger log = LoggerFactory.getLogger(CliToolSearchTool.class);

    public static volatile CliToolSearchTool INSTANCE;

    private static final double WEIGHT_NAME = 3.0;
    private static final double WEIGHT_DESC = 2.0;
    private static final double WEIGHT_SCHEMA = 1.0;

    @PostConstruct
    public void init() {
        INSTANCE = this;
    }

    private static final String PROMPT_EN =
            "Search CLI/script tools discovered from digital space (system, agents, doppel). "
                    + "Use cli_tool with the returned tool_key to run, or mode=help for --help output.";
    private static final String PROMPT_ZH =
            "搜索数字空间（system/agents/doppel）发现的 CLI 或脚本工具。"
                    + "使用 cli_tool 传入 tool_key 执行；mode=help 可拉取 --help 说明。";

    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    @Tool(name = "cli_search", description = "Search CLI tools by natural language query. Returns tool_key and package. Use cli_tool to invoke.")
    public String cliSearch(
            @ToolParam(description = "Natural language description of the capability you need") String query,
            @ToolParam(description = "Filter by package id (e.g. mail, tfs). Optional.", required = false) String packageId,
            @ToolParam(description = "Max results, default 10", required = false) Integer topK) {

        if (query == null || query.isBlank()) {
            return "Error: 'query' is required.";
        }
        if (CliToolService.INSTANCE == null) {
            return "Error: CliToolService not initialized.";
        }
        List<CliToolEntry> all = CliToolService.INSTANCE.getEntriesForAgent(resolveCurrentAgent());
        if (all.isEmpty()) {
            return "No CLI tools in catalog. Check digital space tools/ and tool.yaml.";
        }

        int limit = topK != null && topK > 0 ? Math.min(topK, 30) : 10;
        String[] tokens = tokenize(query);
        List<Scored> scored = new ArrayList<>();

        for (CliToolEntry entry : all) {
            if (packageId != null && !packageId.isBlank()
                    && !entry.packageCode().toLowerCase(Locale.ROOT).contains(packageId.toLowerCase(Locale.ROOT))) {
                continue;
            }
            double score = scoreEntry(entry, tokens);
            if (score > 0) {
                scored.add(new Scored(entry, score));
            }
        }
        scored.sort((a, b) -> Double.compare(b.score, a.score));
        if (scored.isEmpty()) {
            return "No matching CLI tools for: '" + query + "'";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Found ").append(Math.min(limit, scored.size())).append(" CLI tool(s) for '")
                .append(query).append("'\n\n");
        for (int i = 0; i < Math.min(limit, scored.size()); i++) {
            Scored s = scored.get(i);
            sb.append(i + 1).append(". **").append(s.entry.exposeAs()).append("**\n");
            sb.append("   package: ").append(s.entry.packageCode()).append("\n");
            sb.append("   permission: ").append(s.entry.permission()).append("\n");
            if (s.entry.description() != null && !s.entry.description().isBlank()) {
                String d = s.entry.description();
                if (d.length() > 200) {
                    d = d.substring(0, 200) + "...";
                }
                sb.append("   description: ").append(d).append("\n");
            }
            sb.append("\n");
        }
        sb.append("Use cli_tool(tool_key='").append(scored.get(0).entry.exposeAs())
                .append("', mode='run', arguments='{...}') to invoke.");
        log.debug("cli_search query='{}' hits={}", query, Math.min(limit, scored.size()));
        return sb.toString();
    }

    private static AgentInfo resolveCurrentAgent() {
        String agentName = ContextHolder.getAgentName();
        if (agentName == null || agentName.isBlank() || AgentService.INSTANCE == null) {
            return null;
        }
        return AgentService.INSTANCE.getAgent(agentName);
    }

    private double scoreEntry(CliToolEntry entry, String[] tokens) {
        double score = 0;
        String name = entry.exposeAs().toLowerCase(Locale.ROOT);
        String code = entry.toolCode() != null ? entry.toolCode().toLowerCase(Locale.ROOT) : "";
        String desc = entry.description() != null ? entry.description().toLowerCase(Locale.ROOT) : "";
        String schema = entry.inputSchemaJson() != null ? entry.inputSchemaJson().toLowerCase(Locale.ROOT) : "";
        for (String token : tokens) {
            if (token.isEmpty()) {
                continue;
            }
            if (name.contains(token) || code.contains(token)) {
                score += WEIGHT_NAME;
            }
            if (desc.contains(token)) {
                score += WEIGHT_DESC;
            }
            if (schema.contains(token)) {
                score += WEIGHT_SCHEMA;
            }
        }
        return score;
    }

    String[] tokenize(String query) {
        String[] parts = query.toLowerCase(Locale.ROOT).split("[\\s,;，；。、/\\\\\\-_]+");
        List<String> tokens = new ArrayList<>();
        for (String p : parts) {
            p = p.trim();
            if (!p.isEmpty()) {
                tokens.add(p);
            }
        }
        return tokens.stream().distinct().toArray(String[]::new);
    }

    private record Scored(CliToolEntry entry, double score) {}
}
