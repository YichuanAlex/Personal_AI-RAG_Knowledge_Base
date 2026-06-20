package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentSpaceScanner;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.asset.avatar.AvatarRegistry;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.bundle.BundleRef;
import com.winning.ihs.agentrt.asset.bundle.BundleRootResolver;
import com.winning.ihs.agentrt.asset.bundle.McpResource;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolver;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolved;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.asset.group.GroupSeatScope;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.tools.cli.CliToolEntry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 使用工作区真实 {@code agentrt/dgspace}，验证 system / agents / doppel / groups
 * 目录配置与 RuntimeAssetsLoader、Registry 最终加载结果一致。
 */
@EnabledIf("com.winning.ihs.agentrt.asset.dgspace.DgspaceTestSupport#isRepoPresent")
class DgspaceResourceAlignmentIntegrationTest {

    private static final String SESSION = "ses_resource_alignment";
    private static final String USER_CODE = "admin";

    private DgspaceTestSupport.Session session;
    private DgspaceService svc;

    @BeforeEach
    void setUp() {
        Assumptions.assumeTrue(DgspaceTestSupport.isRepoPresent());
        session = DgspaceTestSupport.open();
        svc = session.service();
    }

    @AfterEach
    void tearDown() {
        GroupSessionBinder.unbind(SESSION);
        RequestCtx.clear();
        if (session != null) {
            session.close();
        }
    }

    @Test
    void catalogDirsMatchDiskLayout() throws Exception {
        Path agentsRoot = svc.contentRoot(ContentKind.AGENTS);
        List<String> configuredAgentDirs = AgentSpaceScanner.listAgentConfigFiles(agentsRoot).stream()
                .map(AgentSpaceScanner::agentIdFromConfigPath)
                .distinct()
                .sorted()
                .toList();

        assertThat(svc.listAgentDirIds()).containsExactlyInAnyOrderElementsOf(
                DgSpacePaths.listChildDirNames(agentsRoot, true));
        assertThat(configuredAgentDirs).containsExactlyInAnyOrder("emrqc", "mdtms", "npcx", "stkhds");
        assertThat(svc.listAgents().keySet()).containsAll(configuredAgentDirs);

        assertThat(svc.listGroupDirIds()).containsExactlyInAnyOrder("clinical-team", "stock-team");
        assertThat(svc.listGroups()).extracting(GroupInfo::getId)
                .containsExactlyInAnyOrder("clinical-team", "stock-team");

        assertThat(svc.listDoppelUserIds()).containsExactly(USER_CODE);
    }

    @Test
    void systemBundleMatchesConfiguredResources() {
        BundleAssets system = svc.system();

        assertThat(system.mcps()).extracting(McpResource::name)
                .contains("img", "tfs");
        assertThat(system.mcps().stream()
                .filter(m -> "img".equals(m.name()))
                .findFirst().orElseThrow()
                .config().getUrl()).isEqualTo("http://127.0.0.1:5700/mcp/img");

        assertThat(system.cliTools()).extracting(CliToolEntry::exposeAs)
                .contains("system_ping", "system_echo", "system_calc",
                        "system_mail_read_email", "system_mail_send_email");
        assertThat(system.rest()).isNotEmpty();

        DgspaceService.ScanSummary summary = svc.scanSummary();
        assertThat(summary.systemMcps()).isEqualTo(system.mcps().size());
        assertThat(summary.systemCliTools()).isEqualTo(system.cliTools().size());
        assertThat(summary.systemRest()).isEqualTo(system.rest().size());
        assertThat(summary.systemJobs()).isEqualTo(system.jobs().size());
    }

    @Test
    void agentsLoadSkillsAndMcpFromDotAgent() {
        AgentInfo mdtms = svc.getAgent("mdtms");
        assertThat(mdtms).isNotNull();
        assertThat(mdtms.getOptions())
                .containsEntry(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, "mdtms");

        BundleAssets mdtmsAssets = svc.assetsFor(mdtms);
        assertThat(mdtmsAssets.mcps()).extracting(McpResource::name).contains("mdt-clinical");
        assertThat(BundleRootResolver.resolveBundleRefsForAgent(mdtms).stream()
                .map(BundleRef::bundleId)).contains("system", "agent-mdtms");

        AgentInfo npcx = svc.getAgent("npcx");
        BundleAssets npcxAssets = svc.assetsFor(npcx);
        assertThat(npcxAssets.skills()).extracting(SkillInfo::getName)
                .contains("主线预测", "主线龙一", "主线龙二", "估值分析", "研报分析", "财报分析", "资金流向");
    }

    @Test
    void doppelAvatarsMatchManifestAndResolveBySeatName() {
        List<AvatarInfo> avatars = svc.listAvatars(USER_CODE);
        assertThat(avatars).extracting(AvatarInfo::getAvatarDir)
                .containsExactlyInAnyOrder("emolin", "emrwrt", "fundfl", "ldrone", "lngtwo", "riskct");

        AvatarInfo emolin = svc.getAvatar(USER_CODE, "seat-emolin");
        assertThat(emolin).isNotNull();
        assertThat(emolin.getAvatarDir()).isEqualTo("emolin");
        assertThat(emolin.getName()).isEqualTo("seat-emolin");
        assertThat(emolin.getModel()).isNotNull();
        assertThat(emolin.getModel().getProviderID()).isEqualTo("wxp-dashscope");
        assertThat(emolin.getSteps()).isEqualTo(24);

        BundleAssets avatarAssets = RuntimeAssetsLoader.resolveFor(emolin);
        assertThat(BundleRootResolver.resolveBundleRefs(null, USER_CODE, "emolin").stream()
                .map(BundleRef::bundleId))
                .contains("system", "doppel-avatar-emolin");
        assertThat(avatarAssets.skills()).isEmpty();
    }

    @Test
    void stockTeamGroupConfigAlignsWithRegistryAndBundle() {
        GroupInfo group = svc.getGroup("stock-team");
        assertThat(group).isNotNull();
        assertThat(group.getCoordinatorAgent()).isEqualTo("stkhds");
        assertThat(group.getMembers()).hasSize(5);
        assertThat(group.getBundleRoot()).contains(".agent");
        assertThat(group.resolveMemberIdByAgent("seat-emolin")).isEqualTo("emolin");

        Set<String> groupSkillNames = groupSkillsOnDisk(group);
        BundleAssets groupBundle = RuntimeAssetsLoader.loadMerged(List.of(
                new BundleRef(Path.of(group.getBundleRoot()), GroupSeatScope.PRIORITY_GROUP, "group-stock-team")));
        assertThat(groupBundle.skills()).extracting(SkillInfo::getName)
                .containsExactlyInAnyOrderElementsOf(groupSkillNames);
        assertThat(groupBundle.mcps()).extracting(McpResource::name).contains("tdx", "tushare");
    }

    @Test
    void eachStockTeamSeatAllowedSkillsExistInMergedAssets() {
        GroupInfo group = GroupRegistry.get("stock-team");
        assertThat(group).isNotNull();

        GroupSessionBinder.bind(SESSION, "stock-team");
        RequestCtx.setCurrent(SESSION, USER_CODE, null);

        for (GroupMember seat : group.getMembers()) {
            GroupMemberResolved resolved = GroupMemberResolver.resolve(seat);
            assertThat(resolved).as("seat %s resolves avatar", seat.getId()).isNotNull();

            List<BundleRef> roots = GroupSeatScope.resolveBundleRoots(seat, SESSION, resolved.executorAgentName());
            assertThat(roots.stream().map(BundleRef::bundleId))
                    .contains("group-stock-team", "doppel-avatar-" + seat.getRef().getAvatarId());

            BundleAssets assets = RuntimeAssetsLoader.loadMerged(roots);
            Set<String> loadedSkills = assets.skills().stream()
                    .map(SkillInfo::getName)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            Set<String> loadedMcps = assets.mcps().stream()
                    .map(McpResource::name)
                    .collect(Collectors.toCollection(LinkedHashSet::new));

            for (String skill : seat.getSkills().getAllow()) {
                assertThat(loadedSkills)
                        .as("seat %s skill %s", seat.getId(), skill)
                        .contains(skill);
            }
            for (String mcp : seat.getMcp().getAllow()) {
                assertThat(loadedMcps)
                        .as("seat %s mcp %s", seat.getId(), mcp)
                        .contains(mcp);
            }
        }
    }

    @Test
    void effectiveAgentMergesSeatPolicyOverManifest() {
        GroupSessionBinder.bind(SESSION, "stock-team");
        RequestCtx.setCurrent(SESSION, USER_CODE, null);

        AgentInfo effective = EffectiveAgentResolver.resolveEffectiveAgent(SESSION, "seat-emolin");
        assertThat(effective).isNotNull();
        assertThat(effective.getName()).isEqualTo("seat-emolin");
        assertThat(effective.getSkills().getAllow()).containsExactly("主线预测");
        assertThat(effective.getMcp().getAllow()).containsExactlyInAnyOrder("tdx", "tushare");
        assertThat(effective.getDisplayName()).isEqualTo("情绪主线席");
    }

    @Test
    void scanSummaryCountsMatchCatalog() {
        DgspaceService.ScanSummary summary = svc.scanSummary();
        assertThat(summary.repoPresent()).isTrue();
        assertThat(summary.agentDirCount()).isEqualTo(svc.listAgentDirIds().size());
        assertThat(summary.agentRegisteredCount()).isGreaterThanOrEqualTo(4);
        assertThat(summary.groupDirCount()).isEqualTo(2);
        assertThat(summary.groupRegisteredCount()).isEqualTo(2);
        assertThat(summary.doppelUserCount()).isEqualTo(1);
        assertThat(summary.systemMcps()).isGreaterThanOrEqualTo(2);
    }

    private static Set<String> groupSkillsOnDisk(GroupInfo group) {
        Path skillsRoot = Path.of(group.getBundleRoot()).resolve("skills");
        if (!Files.isDirectory(skillsRoot)) {
            return Set.of();
        }
        return DgSpacePaths.listChildDirNames(skillsRoot, true).stream()
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
