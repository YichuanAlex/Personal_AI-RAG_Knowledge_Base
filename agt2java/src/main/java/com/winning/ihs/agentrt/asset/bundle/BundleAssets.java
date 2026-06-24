package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.job.definition.JobDefYamlParser.ParsedJobDef;
import com.winning.ihs.agentrt.tools.cli.CliToolEntry;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 单个 Bundle 根目录加载后的<strong>完整业务资源快照</strong>。
 *
 * <p>对应磁盘上的一棵资源树，例如：
 * <ul>
 *   <li>{@code dgspace/system/}</li>
 *   <li>{@code dgspace/agents/{id}/.agent/}</li>
 *   <li>{@code dgspace/doppel/{user}/{avatar}/.agent/}</li>
 *   <li>{@code dgspace/groups/{id}/.agent/}</li>
 * </ul>
 *
 * <p>由 {@link BundleService#load(BundleRef)} 产出的<strong>原始</strong>单 bundle 快照；
 * 多 bundle 合并见 {@link BundleAssetsMerger} / {@link RuntimeAssetsLoader}。
 */
public final class BundleAssets {

    private final BundleRef ref;
    private final List<SkillInfo> skills;
    private final List<CliToolEntry> cliTools;
    private final List<McpResource> mcps;
    private final A2uiSlice a2ui;
    private final List<RestSlice> rest;
    private final DbSlice db;
    private final List<ParsedJobDef> jobs;

    public static BundleAssets empty(String bundleId) {
        String id = bundleId != null && !bundleId.isBlank() ? bundleId : "empty";
        return new BundleAssets(
                new BundleRef(null, 0, id),
                List.of(), List.of(), List.of(),
                A2uiSlice.empty(), List.of(), DbSlice.empty(), List.of());
    }

    public BundleAssets(BundleRef ref,
                        List<SkillInfo> skills,
                        List<CliToolEntry> cliTools,
                        List<McpResource> mcps,
                        A2uiSlice a2ui,
                        List<RestSlice> rest,
                        DbSlice db,
                        List<ParsedJobDef> jobs) {
        this.ref = ref;
        this.skills = List.copyOf(skills);
        this.cliTools = List.copyOf(cliTools);
        this.mcps = List.copyOf(mcps);
        this.a2ui = a2ui != null ? a2ui : A2uiSlice.empty();
        this.rest = List.copyOf(rest);
        this.db = db != null ? db : DbSlice.empty();
        this.jobs = List.copyOf(jobs);
    }

    public BundleRef ref() { return ref; }

    public Path root() {
        return ref != null ? ref.path() : null;
    }

    public String bundleId() {
        return ref != null ? ref.bundleId() : null;
    }

    public int priority() {
        return ref != null ? ref.priority() : 0;
    }

    public List<SkillInfo> skills() { return skills; }

    public List<CliToolEntry> cliTools() { return cliTools; }

    public List<McpResource> mcps() { return mcps; }

    public A2uiSlice a2ui() { return a2ui; }

    public List<RestSlice> rest() { return rest; }

    public DbSlice db() { return db; }

    public List<ParsedJobDef> jobs() { return jobs; }

    public Set<String> mcpServerNames() {
        return mcps.stream().map(McpResource::name).collect(Collectors.toUnmodifiableSet());
    }
}
