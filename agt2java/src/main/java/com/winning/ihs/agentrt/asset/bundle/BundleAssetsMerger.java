package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.job.definition.JobDefYamlParser.ParsedJobDef;
import com.winning.ihs.agentrt.tools.cli.CliToolEntry;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 多 {@link BundleAssets} 合并 — 二元 {@link #merge} 为原语，{@link #mergeAll} 按列表顺序折叠。
 *
 * <p>合并语义：skills/cli/mcp/a2ui/rest/job 同名保留先出现的层；
 * db datasources 后者覆盖同名，schema 路径累加，configFile 取最后非 null。
 */
public final class BundleAssetsMerger {

    private BundleAssetsMerger() {}

    public static BundleAssets mergeAll(List<BundleAssets> layers) {
        if (layers == null || layers.isEmpty()) {
            return BundleAssets.empty("merged");
        }
        BundleAssets merged = BundleAssets.empty("merged");
        for (BundleAssets layer : layers) {
            if (layer != null) {
                merged = merge(merged, layer);
            }
        }
        return merged;
    }

    public static BundleAssets merge(BundleAssets base, BundleAssets overlay) {
        if (overlay == null) {
            return base != null ? base : BundleAssets.empty("merged");
        }
        if (base == null) {
            return overlay;
        }

        LinkedHashMap<String, SkillInfo> skills = indexSkills(base.skills());
        mergeSkills(skills, overlay.skills());

        LinkedHashMap<String, CliToolEntry> cliTools = indexCliTools(base.cliTools());
        mergeCliTools(cliTools, overlay.cliTools());

        LinkedHashMap<String, McpResource> mcps = indexMcps(base.mcps());
        mergeMcps(mcps, overlay.mcps());

        LinkedHashMap<String, A2uiForm> a2uiForms = indexA2ui(base.a2ui().forms());
        mergeA2ui(a2uiForms, overlay.a2ui().forms());

        LinkedHashMap<String, RestSlice> rest = indexRest(base.rest());
        mergeRest(rest, overlay.rest());

        DbSlice db = mergeDb(base.db(), overlay.db());

        LinkedHashMap<String, ParsedJobDef> jobs = indexJobs(base.jobs());
        mergeJobs(jobs, overlay.jobs());

        A2uiSlice a2ui = mergeA2uiSlice(base.a2ui(), overlay.a2ui(), List.copyOf(a2uiForms.values()));
        BundleRef ref = mergeRef(base.ref(), overlay.ref());

        return new BundleAssets(
                ref,
                List.copyOf(skills.values()),
                List.copyOf(cliTools.values()),
                List.copyOf(mcps.values()),
                a2ui,
                List.copyOf(rest.values()),
                db,
                List.copyOf(jobs.values()));
    }

    public static BundleAssets labeled(BundleAssets assets, String bundleId) {
        if (assets == null) {
            return BundleAssets.empty(bundleId);
        }
        BundleRef ref = assets.ref();
        BundleRef labeled = new BundleRef(
                ref != null ? ref.path() : null,
                ref != null ? ref.priority() : 0,
                bundleId != null && !bundleId.isBlank() ? bundleId : ref != null ? ref.bundleId() : "merged");
        return new BundleAssets(
                labeled,
                assets.skills(),
                assets.cliTools(),
                assets.mcps(),
                assets.a2ui(),
                assets.rest(),
                assets.db(),
                assets.jobs());
    }

    private static BundleRef mergeRef(BundleRef base, BundleRef overlay) {
        if (overlay != null && overlay.bundleId() != null && !overlay.bundleId().isBlank()) {
            return overlay;
        }
        return base != null ? base : overlay;
    }

    private static A2uiSlice mergeA2uiSlice(A2uiSlice base, A2uiSlice overlay, List<A2uiForm> forms) {
        Path root = overlay.root() != null ? overlay.root() : base.root();
        return new A2uiSlice(root, forms);
    }

    private static LinkedHashMap<String, SkillInfo> indexSkills(List<SkillInfo> skills) {
        LinkedHashMap<String, SkillInfo> map = new LinkedHashMap<>();
        mergeSkills(map, skills);
        return map;
    }

    private static LinkedHashMap<String, CliToolEntry> indexCliTools(List<CliToolEntry> tools) {
        LinkedHashMap<String, CliToolEntry> map = new LinkedHashMap<>();
        mergeCliTools(map, tools);
        return map;
    }

    private static LinkedHashMap<String, McpResource> indexMcps(List<McpResource> mcps) {
        LinkedHashMap<String, McpResource> map = new LinkedHashMap<>();
        mergeMcps(map, mcps);
        return map;
    }

    private static LinkedHashMap<String, A2uiForm> indexA2ui(List<A2uiForm> forms) {
        LinkedHashMap<String, A2uiForm> map = new LinkedHashMap<>();
        mergeA2ui(map, forms);
        return map;
    }

    private static LinkedHashMap<String, RestSlice> indexRest(List<RestSlice> slices) {
        LinkedHashMap<String, RestSlice> map = new LinkedHashMap<>();
        mergeRest(map, slices);
        return map;
    }

    private static LinkedHashMap<String, ParsedJobDef> indexJobs(List<ParsedJobDef> jobs) {
        LinkedHashMap<String, ParsedJobDef> map = new LinkedHashMap<>();
        mergeJobs(map, jobs);
        return map;
    }

    private static void mergeSkills(LinkedHashMap<String, SkillInfo> target, List<SkillInfo> found) {
        for (SkillInfo skill : found) {
            target.putIfAbsent(skill.getName(), skill);
        }
    }

    private static void mergeCliTools(LinkedHashMap<String, CliToolEntry> target, List<CliToolEntry> found) {
        for (CliToolEntry entry : found) {
            if (entry.exposeAs() != null) {
                target.putIfAbsent(entry.exposeAs(), entry);
            }
        }
    }

    private static void mergeMcps(LinkedHashMap<String, McpResource> target, List<McpResource> found) {
        for (McpResource mcp : found) {
            target.putIfAbsent(mcp.name(), mcp);
        }
    }

    private static void mergeA2ui(LinkedHashMap<String, A2uiForm> target, List<A2uiForm> found) {
        for (A2uiForm form : found) {
            target.putIfAbsent(form.formId(), form);
        }
    }

    private static void mergeRest(LinkedHashMap<String, RestSlice> target, List<RestSlice> found) {
        for (RestSlice slice : found) {
            target.putIfAbsent(slice.partition().code(), slice);
        }
    }

    private static DbSlice mergeDb(DbSlice base, DbSlice overlay) {
        if (overlay == null || overlay.datasources().isEmpty() && overlay.configFile() == null
                && overlay.schemaFiles().isEmpty()) {
            return base != null ? base : DbSlice.empty();
        }
        if (base == null) {
            return overlay;
        }
        LinkedHashMap<String, DatasourceConfig> datasources = new LinkedHashMap<>(base.datasources());
        datasources.putAll(overlay.datasources());
        List<Path> schemaFiles = new ArrayList<>(base.schemaFiles());
        schemaFiles.addAll(overlay.schemaFiles());
        Path configFile = overlay.configFile() != null ? overlay.configFile() : base.configFile();
        if (datasources.isEmpty() && configFile == null && schemaFiles.isEmpty()) {
            return DbSlice.empty();
        }
        return new DbSlice(configFile, Map.copyOf(datasources), List.copyOf(schemaFiles));
    }

    private static void mergeJobs(LinkedHashMap<String, ParsedJobDef> target, List<ParsedJobDef> found) {
        for (ParsedJobDef job : found) {
            target.putIfAbsent(job.getName(), job);
        }
    }
}
