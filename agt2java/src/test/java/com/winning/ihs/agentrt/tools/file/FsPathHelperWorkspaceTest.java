package com.winning.ihs.agentrt.tools.file;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentRegistry;
import com.winning.ihs.agentrt.asset.space.WorkspaceRef;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 复现"构建智能体写前端工作空间被拒"场景：fullAccess build 智能体 + 工作空间 cwd，
 * 验证 FsPathHelper.resolveWritePath 允许写到工作空间下（修复前会被收紧到 dgspace repoRoot 而拒绝）。
 */
class FsPathHelperWorkspaceTest {

    @TempDir
    Path temp;

    private String origRepoRoot;
    private String origRootDir;
    private Path repoRoot;
    private Path workspace;

    @BeforeEach
    void setUp() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        origRepoRoot = props.getDgSpace().getRepoRoot();
        origRootDir = props.getRootDir();

        repoRoot = temp.resolve("dgspace");
        Files.createDirectories(repoRoot.resolve("system"));
        Files.createDirectories(repoRoot.resolve("agents"));
        workspace = temp.resolve("ws");
        Files.createDirectories(workspace);

        props.setRootDir(temp.toString());
        props.getDgSpace().setRepoRoot(repoRoot.toString());
        props.getDgSpace().getSystem().setLocal("system");
        props.getDgSpace().getAgents().setLocal("agents");
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl(null);

        // 注册 fullAccess build 智能体
        AgentRegistry.register("build", AgentInfo.builder().name("build").fullAccess(true).build());
        ContextHolder.setAgentName("build");

        RequestCtx.setCurrent("s_ws", "u1", null);
        InstanceContext.set(workspace.toString());
        RequestCtx.captureSessionDirectory();
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
        InstanceContext.clear();
        ContextHolder.setAgentName(null);
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(origRepoRoot);
        props.setRootDir(origRootDir);
    }

    @Test
    void writeBeginToWorkspaceAbsolutePathSucceeds() {
        Path target = workspace.resolve("西方历史文章.md");
        Path resolved = FsPathHelper.resolveWritePath(target.toString());
        assertThat(resolved).isEqualTo(target.toAbsolutePath().normalize());
    }

    @Test
    void writeBeginRelativePathFallsIntoWorkspace() {
        Path resolved = FsPathHelper.resolveWritePath("note.txt");
        assertThat(resolved).isEqualTo(workspace.resolve("note.txt").toAbsolutePath().normalize());
    }

    @Test
    void writeBeginToDgspaceRepoRootStillAllowed() {
        Path target = repoRoot.resolve("agents/foo.md");
        Path resolved = FsPathHelper.resolveWritePath(target.toString());
        assertThat(resolved).isEqualTo(target.toAbsolutePath().normalize());
    }

    @Test
    void writeBeginOutsideWorkspaceAndRepoRejected() throws Exception {
        Path outside = temp.resolve("outside");
        Files.createDirectories(outside);
        Path target = outside.resolve("x.txt");
        try {
            FsPathHelper.resolveWritePath(target.toString());
            assertThat(false).as("should reject path outside workspace & repo").isTrue();
        } catch (Exception e) {
            assertThat(e.getMessage()).contains("outside digital space");
        }
    }

    @Test
    void readRelativePathInFrontendWorkspaceSucceeds() throws Exception {
        Path target = workspace.resolve("隋唐历史.md");
        Files.writeString(target, "hello history");

        Map<String, Object> result = new ReadTool().read("隋唐历史.md", null);
        assertThat(result).doesNotContainKey("error");
        assertThat(result.get("content")).isEqualTo("hello history");
    }

    @Test
    void readAtPrefixedRelativePathInFrontendWorkspaceSucceeds() throws Exception {
        Path target = workspace.resolve("note.md");
        Files.writeString(target, "at prefix");

        Map<String, Object> result = new ReadTool().read("@note.md", null);
        assertThat(result).doesNotContainKey("error");
        assertThat(result.get("content")).isEqualTo("at prefix");
    }

    @Test
    void prepareEmptyFileCreatesFileInWorkspace() {
        // 复现 write_begin 的完整落盘路径：WriteFileSupport.prepareEmptyFile → resolveWritePath + Files.writeString
        Path target = workspace.resolve("西方历史文章.md");
        java.util.Map<String, Object> result = WriteFileSupport.prepareEmptyFile(target.toString());
        assertThat(result.containsKey("error")).as("write_begin should succeed, result=" + result).isFalse();
        assertThat(Files.exists(target)).isTrue();
        assertThat(result.get("path")).isEqualTo(target.toAbsolutePath().normalize().toString());
    }

    @Test
    void writeSucceedsWhenWorkspaceBoundAsMaterialsRoot() {
        // 真实 build 智能体场景：bindWorkspace 会把 dgSpaceRef.materialsRoot 设为前端工作空间，
        // 使工作空间同时进入 allowedReadRoots（只读根）。修复前会据此拒绝写入工作空间。
        WorkspaceRef ref = new WorkspaceRef(WorkspaceRef.SpaceType.AGENT, "build", workspace, "build", null, "u1");
        RequestCtx.setDgSpaceRef(ref);

        Path target = workspace.resolve("明朝历史文章.md");
        java.util.Map<String, Object> result = WriteFileSupport.prepareEmptyFile(target.toString());
        assertThat(result.containsKey("error")).as("write should succeed, result=" + result).isFalse();
        assertThat(Files.exists(target)).isTrue();

        // 相对路径同样应落到工作空间
        java.util.Map<String, Object> rel = WriteFileSupport.prepareEmptyFile("note2.txt");
        assertThat(rel.containsKey("error")).as("relative write should succeed, result=" + rel).isFalse();
        assertThat(Files.exists(workspace.resolve("note2.txt"))).isTrue();
    }

    @Test
    void boundAgentRelativeWritesGoToFrontendAndMaterialsAlsoWritable() throws Exception {
        // 非 fullAccess 智能体（如 mdtms）绑定独立物料工作空间：前端工作空间（cwd）优先，物料工作空间也可写。
        AgentRegistry.register("mdtms_env", com.winning.ihs.agentrt.asset.agent.AgentInfo.builder()
                .name("mdtms_env").fullAccess(false).build());
        ContextHolder.setAgentName("mdtms_env");

        Path materialsRoot = temp.resolve("materials");
        Files.createDirectories(materialsRoot);
        WorkspaceRef ref = new WorkspaceRef(WorkspaceRef.SpaceType.AGENT, "mdtms", materialsRoot, "mdtms", null, "u1");
        RequestCtx.setDgSpaceRef(ref);

        // 相对路径 → 落到前端工作空间（cwd = sessionDirectory），不是 materialsRoot
        java.util.Map<String, Object> rel = WriteFileSupport.prepareEmptyFile("rel.md");
        assertThat(rel.containsKey("error")).as("relative write should succeed, result=" + rel).isFalse();
        assertThat(Files.exists(workspace.resolve("rel.md"))).as("relative write lands in frontend workspace").isTrue();
        assertThat(Files.exists(materialsRoot.resolve("rel.md"))).as("relative write should NOT land in materials").isFalse();

        // 绝对路径写到 materialsRoot 也允许
        Path matFile = materialsRoot.resolve("agent_res.md");
        java.util.Map<String, Object> abs = WriteFileSupport.prepareEmptyFile(matFile.toString());
        assertThat(abs.containsKey("error")).as("materials write should succeed, result=" + abs).isFalse();
        assertThat(Files.exists(matFile)).isTrue();
    }

    @Test
    void listDefaultsToCapturedFrontendWorkspaceNotMaterialsRoot() throws Exception {
        AgentRegistry.register("mdtms_list", AgentInfo.builder().name("mdtms_list").fullAccess(false).build());
        ContextHolder.setAgentName("mdtms_list");

        Path materialsRoot = temp.resolve("agents/mdtms");
        Files.createDirectories(materialsRoot.resolve("jobs"));
        Files.writeString(materialsRoot.resolve("jobs/task.yaml"), "job");
        Files.writeString(workspace.resolve("calculator.html"), "html");

        RequestCtx.setCurrent("s_list", "u1", null);
        InstanceContext.set(workspace.toString());
        RequestCtx.captureSessionDirectory();
        InstanceContext.set(materialsRoot.toString());
        RequestCtx.setDgSpaceRef(new WorkspaceRef(
                WorkspaceRef.SpaceType.AGENT, "mdtms", materialsRoot, "mdtms", null, "u1"));

        Map<String, Object> result = new ListTool().list(null);
        assertThat(result).doesNotContainKey("error");
        assertThat(result.get("title")).isEqualTo(workspace.toAbsolutePath().normalize().toString());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> files = (List<Map<String, Object>>) result.get("files");
        assertThat(files).extracting(f -> f.get("name")).contains("calculator.html");
        assertThat(files).extracting(f -> f.get("name")).doesNotContain("jobs");
    }
}
