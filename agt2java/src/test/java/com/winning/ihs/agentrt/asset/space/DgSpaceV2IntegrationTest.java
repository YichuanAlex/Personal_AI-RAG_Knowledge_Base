package com.winning.ihs.agentrt.asset.space;

import com.winning.ihs.agentrt.asset.bundle.BundleRootResolver;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 针对仓库内 {@code dgspace/} 快照的布局冒烟（目录不存在则跳过）。
 */
class DgSpaceV2IntegrationTest {

    @Test
    void dgspaceLayoutHasFourPartitionsAndAdminEmrwrt() {
        Path dgspace = DgspaceTestSupport.repoRoot();
        Assumptions.assumeTrue(DgspaceTestSupport.isRepoPresent(), "dgspace not present at " + dgspace);
        assertThat(Files.isDirectory(dgspace.resolve("system"))).isTrue();
        assertThat(Files.isDirectory(dgspace.resolve("agents"))).isTrue();
        assertThat(Files.isDirectory(dgspace.resolve("groups"))).isTrue();
        assertThat(Files.isDirectory(dgspace.resolve("doppel/admin"))).isTrue();
        assertThat(Files.isDirectory(dgspace.resolve("doppel/admin/emrwrt/.agent"))).isTrue();
        assertThat(Files.isRegularFile(
                dgspace.resolve("doppel/admin/emrwrt/.agent/agent.md"))).isTrue();
        assertThat(Files.isRegularFile(
                dgspace.resolve("doppel/admin/emrwrt/.agent/person/soul.md"))).isTrue();
    }

    @Test
    void allAdminAvatarsHaveRequiredBundleFiles() throws Exception {
        Path dgspace = DgspaceTestSupport.repoRoot();
        Assumptions.assumeTrue(DgspaceTestSupport.isRepoPresent(), "dgspace not present at " + dgspace);
        Path adminRepo = dgspace.resolve("doppel/admin");
        Assumptions.assumeTrue(Files.isDirectory(adminRepo));

        try (var stream = Files.list(adminRepo)) {
            for (Path avatarDir : stream.filter(Files::isDirectory)
                    .filter(p -> !DgSpacePaths.isHiddenOrSharedDir(p.getFileName().toString()))
                    .toList()) {
                String avatarId = avatarDir.getFileName().toString();
                assertThat(Files.isRegularFile(avatarDir.resolve(".agent/agent.md")))
                        .as("%s/.agent/agent.md", avatarId)
                        .isTrue();
                for (String personFile : DgSpacePaths.AVATAR_REQUIRED_PERSON_FILES) {
                    assertThat(Files.isRegularFile(avatarDir.resolve(".agent/person").resolve(personFile)))
                            .as("%s/.agent/person/%s", avatarId, personFile)
                            .isTrue();
                }
            }
        }
    }

    @Test
    void scanRealDgspaceFindsStockTeamAndNpcxSkills() throws Exception {
        Assumptions.assumeTrue(DgspaceTestSupport.isRepoPresent());
        try (DgspaceTestSupport.Session ignored = DgspaceTestSupport.open()) {
            BundleAssets assets = RuntimeAssetsLoader.loadMerged(BundleRootResolver.resolveAllBundleRefs());
            var names = assets.skills().stream()
                    .map(SkillInfo::getName)
                    .collect(java.util.stream.Collectors.toSet());
            assertThat(names).contains("主线预测", "主线龙一", "主线龙二");
            assertThat(names).containsAnyOf("估值分析", "财报分析", "资金流向");
        }
    }
}
