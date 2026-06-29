package com.winning.ihs.agentic.sync;

import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import com.winning.ihs.agentic.sync.GitDspaceUserRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GitDspaceSyncServiceTest {

    @Test
    void workspaceRootIsSiblingToRunningDir(@TempDir Path tempDir) {
        Path backendDir = tempDir.resolve("backend");
        String previous = System.getProperty("user.dir");
        try {
            System.setProperty("user.dir", backendDir.toString());
            GitDspaceSyncProperties props = new GitDspaceSyncProperties();
            props.setDir("git_dspace");
            GitDspaceSyncService svc = new GitDspaceSyncService(props, tempDir.resolve("dgspace").toString());
            assertThat(svc.workspaceRoot()).isEqualTo(tempDir.resolve("git_dspace").normalize());
        } finally {
            if (previous != null) {
                System.setProperty("user.dir", previous);
            } else {
                System.clearProperty("user.dir");
            }
        }
    }

    @Test
    void resolveRemoteUrls() {
        GitDspaceSyncProperties props = new GitDspaceSyncProperties();
        props.setBaseUrl("http://172.17.1.56:3000/admin/");
        props.getAgents().setPath("agents-repo.git");
        props.getSystem().setPath("system-repo.git");
        props.getUser().setPathTemplate("doppel-{usercode}-repo.git");

        assertThat(props.agentsUrl()).isEqualTo("http://172.17.1.56:3000/admin/agents-repo.git");
        assertThat(props.systemUrl()).isEqualTo("http://172.17.1.56:3000/admin/system-repo.git");
        assertThat(props.userUrl("admin")).isEqualTo("http://172.17.1.56:3000/admin/doppel-admin-repo.git");
    }

    @Test
    void userRegistryTracksFirstRegister() {
        GitDspaceUserRegistry registry = new GitDspaceUserRegistry();
        assertThat(registry.register("admin")).isTrue();
        assertThat(registry.register("admin")).isFalse();
        assertThat(registry.registeredUserCodes()).containsExactly("admin");
    }

    @Test
    void syncAgentCopiesBundleAndWritesMarker(@TempDir Path tempDir) throws Exception {
        // 准备 git_dspace 源
        Path gitRoot = tempDir.resolve("git_dspace");
        Path agentSrc = gitRoot.resolve("agents/coordinator/.agent");
        Files.createDirectories(agentSrc);
        Files.writeString(agentSrc.resolve("agent.md"), "---\ndisplay_name: 协调者\ndescription: 协调智能体\n---\n你好");
        Files.createDirectories(agentSrc.resolve("skills/skill-a"));
        Files.writeString(agentSrc.resolve("skills/skill-a/SKILL.md"), "skill a");

        Path systemSkill = gitRoot.resolve("system/skills/skill-a");
        Files.createDirectories(systemSkill);
        Files.writeString(systemSkill.resolve("SKILL.md"), "system skill a");

        // 准备 dgspace 目标
        Path dgspaceRoot = tempDir.resolve("dgspace");
        Files.createDirectories(dgspaceRoot.resolve("agents"));
        Files.createDirectories(dgspaceRoot.resolve("system"));

        GitDspaceSyncProperties props = new GitDspaceSyncProperties();
        props.setDir(gitRoot.toString());
        props.getAgents().setLocal("agents");
        props.getSystem().setLocal("system");
        GitDspaceSyncService svc = new GitDspaceSyncService(props, dgspaceRoot.toString());

        GitDspaceSyncService.Bindings bindings = GitDspaceSyncService.Bindings.of(
                List.of(new GitDspaceSyncService.ItemRef("skill-a")),
                List.of(), List.of(), List.of());

        GitDspaceSyncService.SyncResult result = svc.syncAgent("coordinator", "协调者", bindings);

        assertThat(result.synced).isTrue();
        assertThat(result.matchedBy).isEqualTo("code");
        // agent bundle 复制到 dgspace
        Path targetAgent = dgspaceRoot.resolve("agents/coordinator/.agent/agent.md");
        assertThat(targetAgent).exists();
        // 标记文件
        assertThat(dgspaceRoot.resolve("agents/coordinator/.agent/.synced-from")).exists();
        // system 资源关联复制
        assertThat(dgspaceRoot.resolve("system/skills/skill-a/SKILL.md")).exists();
        // .git 被跳过（若有）
        assertThat(dgspaceRoot.resolve("agents/coordinator/.git")).doesNotExist();
    }

    @Test
    void syncAgentCopiesSystemResourcesFromAgentMdWhenBindingsEmpty(@TempDir Path tempDir) throws Exception {
        Path gitRoot = tempDir.resolve("git_dspace");
        Path agentSrc = gitRoot.resolve("agents/coordinator");
        Files.createDirectories(agentSrc.resolve(".agent"));
        Files.writeString(agentSrc.resolve(".agent/agent.md"), """
                ---
                skills:
                  allow:
                    - skill-a
                ---
                prompt
                """);

        Path systemSkill = gitRoot.resolve("system/skills/skill-a");
        Files.createDirectories(systemSkill);
        Files.writeString(systemSkill.resolve("SKILL.md"), "system skill a");

        Path dgspaceRoot = tempDir.resolve("dgspace");
        Files.createDirectories(dgspaceRoot.resolve("agents"));

        GitDspaceSyncProperties props = new GitDspaceSyncProperties();
        props.setDir(gitRoot.toString());
        props.getAgents().setLocal("agents");
        props.getSystem().setLocal("system");
        GitDspaceSyncService svc = new GitDspaceSyncService(props, dgspaceRoot.toString());

        GitDspaceSyncService.SyncResult result = svc.syncAgent("coordinator", "协调者",
                GitDspaceSyncService.Bindings.of(null, null, null, null));

        assertThat(result.synced).isTrue();
        assertThat(dgspaceRoot.resolve("system/skills/skill-a/SKILL.md")).exists();
        assertThat(result.resourcesCopied).contains("skill:skill-a");
    }

    @Test
    void syncAgentFallsBackToName(@TempDir Path tempDir) throws Exception {
        Path gitRoot = tempDir.resolve("git_dspace");
        Files.createDirectories(gitRoot.resolve("agents/中文目录/.agent"));
        Files.writeString(gitRoot.resolve("agents/中文目录/.agent/agent.md"), "---\n---\n");

        Path dgspaceRoot = tempDir.resolve("dgspace");
        Files.createDirectories(dgspaceRoot.resolve("agents"));

        GitDspaceSyncProperties props = new GitDspaceSyncProperties();
        props.setDir(gitRoot.toString());
        props.getAgents().setLocal("agents");
        GitDspaceSyncService svc = new GitDspaceSyncService(props, dgspaceRoot.toString());

        // code 找不到，用 name 回退
        GitDspaceSyncService.SyncResult result = svc.syncAgent("missing-code", "中文目录",
                GitDspaceSyncService.Bindings.of(null, null, null, null));

        assertThat(result.synced).isTrue();
        assertThat(result.matchedBy).isEqualTo("name");
        assertThat(dgspaceRoot.resolve("agents/missing-code/.agent/agent.md")).exists();
    }
}
