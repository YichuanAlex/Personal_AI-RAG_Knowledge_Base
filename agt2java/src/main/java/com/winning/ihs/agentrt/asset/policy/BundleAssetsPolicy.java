package com.winning.ihs.agentrt.asset.policy;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.bundle.A2uiForm;
import com.winning.ihs.agentrt.asset.bundle.A2uiSlice;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.bundle.DbSlice;
import com.winning.ihs.agentrt.asset.bundle.McpResource;
import com.winning.ihs.agentrt.asset.bundle.RestSlice;
import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.job.definition.JobDefYamlParser.ParsedJobDef;
import com.winning.ihs.agentrt.tools.cli.CliToolEntry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 按 {@link AgentInfo} policy 裁剪 {@link BundleAssets} — 与 {@link BundleAssetsMerger} 对称。 */
public final class BundleAssetsPolicy {

    private BundleAssetsPolicy() {}

    public static BundleAssets apply(BundleAssets raw, AgentInfo agent) {
        if (raw == null) {
            return BundleAssets.empty("empty");
        }
        List<A2uiForm> forms = filterA2ui(raw.a2ui().forms(), agent);
        A2uiSlice a2ui = new A2uiSlice(raw.a2ui().root(), forms);
        return new BundleAssets(
                raw.ref(),
                filterSkills(raw.skills(), agent),
                filterCliTools(raw.cliTools(), agent),
                filterMcps(raw.mcps(), agent),
                a2ui,
                filterRest(raw.rest(), agent),
                filterDb(raw.db(), agent),
                filterJobs(raw.jobs(), agent));
    }

    private static List<SkillInfo> filterSkills(List<SkillInfo> skills, AgentInfo agent) {
        List<SkillInfo> result = new ArrayList<>();
        for (SkillInfo skill : skills) {
            if (AgentResourceAllow.isVisibleSkill(agent, skill.getName())) {
                result.add(skill);
            }
        }
        return List.copyOf(result);
    }

    private static List<CliToolEntry> filterCliTools(List<CliToolEntry> entries, AgentInfo agent) {
        List<CliToolEntry> result = new ArrayList<>();
        for (CliToolEntry entry : entries) {
            String exposeAs = entry.exposeAs();
            if (exposeAs != null && AgentResourceAllow.isCallableTool(agent, exposeAs)) {
                result.add(entry);
            }
        }
        return List.copyOf(result);
    }

    private static List<McpResource> filterMcps(List<McpResource> entries, AgentInfo agent) {
        List<McpResource> result = new ArrayList<>();
        for (McpResource entry : entries) {
            if (AgentResourceAllow.isAllowedMcpServer(agent, entry.name())) {
                result.add(entry);
            }
        }
        return List.copyOf(result);
    }

    private static List<A2uiForm> filterA2ui(List<A2uiForm> forms, AgentInfo agent) {
        List<A2uiForm> result = new ArrayList<>();
        for (A2uiForm form : forms) {
            if (AgentResourceAllow.isVisibleA2ui(agent, form.formId())) {
                result.add(form);
            }
        }
        return List.copyOf(result);
    }

    private static List<RestSlice> filterRest(List<RestSlice> slices, AgentInfo agent) {
        List<RestSlice> result = new ArrayList<>();
        for (RestSlice slice : slices) {
            if (AgentResourceAllow.isAllowedRest(agent, slice.partition().code())) {
                result.add(slice);
            }
        }
        return List.copyOf(result);
    }

    private static DbSlice filterDb(DbSlice db, AgentInfo agent) {
        if (db == null || db.datasources().isEmpty()) {
            return DbSlice.empty();
        }
        LinkedHashMap<String, DatasourceConfig> allowed = new LinkedHashMap<>();
        for (Map.Entry<String, DatasourceConfig> entry : db.datasources().entrySet()) {
            if (AgentResourceAllow.isAllowedDb(agent, entry.getKey())) {
                allowed.put(entry.getKey(), entry.getValue());
            }
        }
        return new DbSlice(db.configFile(), Map.copyOf(allowed), db.schemaFiles());
    }

    private static List<ParsedJobDef> filterJobs(List<ParsedJobDef> jobs, AgentInfo agent) {
        List<ParsedJobDef> result = new ArrayList<>();
        for (ParsedJobDef job : jobs) {
            if (AgentResourceAllow.isAllowedJob(agent, job.getName())) {
                result.add(job);
            }
        }
        return List.copyOf(result);
    }
}
