package com.winning.ihs.agentrt.tools.file;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeContext;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceSpaceRef;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DgSpaceFsToolsTest {

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        RequestCtx.setCurrent("s1", "user-1", null);
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
        InstanceContext.clear();
    }

    @Test
    void listUsesMaterialsRootWhenBound() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Files.createDirectories(materials);
        Files.writeString(materials.resolve("a.txt"), "1");

        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AVATAR,
                "bot-a",
                materials,
                null,
                "avatar-a",
                "user-1"));

        ListTool tool = new ListTool();
        Map<String, Object> result = tool.list(null);
        assertThat(result).doesNotContainKey("error");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> files = (List<Map<String, Object>>) result.get("files");
        assertThat(files).extracting(m -> m.get("name")).contains("a.txt");
    }

    @Test
    void listHidesDotAgentUnderMaterialsRoot() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Files.createDirectories(materials.resolve(".agent"));
        Files.writeString(materials.resolve(".agent/IDENTITY.md"), "secret");
        Files.writeString(materials.resolve("note.pdf"), "ok");

        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AVATAR,
                "bot-a",
                materials,
                null,
                "avatar-a",
                "user-1"));

        ListTool tool = new ListTool();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> files = (List<Map<String, Object>>) tool.list(null).get("files");
        assertThat(files).extracting(m -> m.get("name")).containsExactly("note.pdf");
    }

    @Test
    void readRejectsSiblingAvatarFile() throws Exception {
        Path usersRoot = tempDir.resolve("users");
        Path avatarA = usersRoot.resolve("avatar-a-repo");
        Path avatarB = usersRoot.resolve("avatar-b-repo");
        Files.createDirectories(avatarA);
        Files.createDirectories(avatarB);
        Files.writeString(avatarB.resolve("secret.txt"), "secret");

        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AVATAR,
                "bot-a",
                avatarA,
                null,
                "avatar-a-repo",
                "user-1"));

        ReadTool tool = new ReadTool();
        Map<String, Object> result = tool.read(avatarB.resolve("secret.txt").toString(), null);
        assertThat(result).containsKey("error");
    }

    @Test
    void writeAllowsFileUnderMaterialsRoot() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Files.createDirectories(materials);

        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AVATAR,
                "bot-a",
                materials,
                null,
                "avatar-a",
                "user-1"));

        WriteTool tool = new WriteTool();
        Map<String, Object> result = tool.write("report.md", "hello");
        assertThat(result).doesNotContainKey("error");
        assertThat(Files.readString(materials.resolve("report.md"))).isEqualTo("hello");
    }

    @Test
    void writeRejectsPathOutsideMaterialsRoot() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Path outside = tempDir.resolve("outside");
        Files.createDirectories(materials);
        Files.createDirectories(outside);

        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AVATAR,
                "bot-a",
                materials,
                null,
                "avatar-a",
                "user-1"));

        WriteTool tool = new WriteTool();
        Map<String, Object> result = tool.write(outside.resolve("bad.txt").toString(), "x");
        assertThat(result).containsKey("error");
    }

    @Test
    void writeAllowsNativeBuildAgentSessionWorkspace() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String originalRoot = props.getRootDir();
        String originalRepo = props.getDgSpace().getRepoRoot();
        boolean agentsEnabled = props.getDgSpace().getAgents().isEnabled();
        try {
            props.setRootDir(tempDir.toString());
            props.getDgSpace().setRepoRoot("dspace");
            props.getDgSpace().getAgents().setEnabled(true);

            Path wspace = tempDir.resolve("dspace/wspace");
            Files.createDirectories(wspace);
            Files.createDirectories(tempDir.resolve("dspace/system/skills"));
            Files.createDirectories(tempDir.resolve("dspace/agents"));
            Files.createDirectories(tempDir.resolve("dspace/doppel"));
            InstanceContext.set(wspace.toString());

            AgentInfo build = AgentInfo.builder().name("build").native_(true).options(Map.of()).build();
            DgSpaceRuntimeContext.resolve(build, null).ifPresent(RequestCtx::setDgSpaceRef);

            WriteTool tool = new WriteTool();
            Map<String, Object> result = tool.write(wspace.resolve("file-structure.md").toString(), "# doc");
            assertThat(result).doesNotContainKey("error");
            assertThat(Files.readString(wspace.resolve("file-structure.md"))).isEqualTo("# doc");
        } finally {
            props.setRootDir(originalRoot);
            props.getDgSpace().setRepoRoot(originalRepo);
            props.getDgSpace().getAgents().setEnabled(agentsEnabled);
        }
    }

    @Test
    void readUsesRelativePathUnderMaterialsRoot() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Files.createDirectories(materials);
        Files.writeString(materials.resolve("note.md"), "hello");

        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AGENT,
                "coordinator",
                materials,
                "coordinator",
                null,
                null));

        ReadTool tool = new ReadTool();
        Map<String, Object> result = tool.read("note.md", null);
        assertThat(result).containsEntry("content", "hello");
    }

    @Test
    void grepIncludeMatchesNestedFilesByFileName() throws Exception {
        Path sourceRoot = tempDir.resolve("src/main/java");
        Path sourceFile = sourceRoot.resolve("com/example/Demo.java");
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, "package com.example;\nclass Demo { ThreadLocal<String> ctx; }\n");

        Map<String, Object> result = new GrepTool().grep(
                "ThreadLocal",
                sourceRoot.toString(),
                "*.java");

        assertThat(result).doesNotContainKey("error");
        assertThat(result).containsEntry("title", "ThreadLocal");
        assertThat(String.valueOf(result.get("output"))).contains("Demo.java");
        assertThat(String.valueOf(result.get("output"))).contains("ThreadLocal");
        @SuppressWarnings("unchecked")
        Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
        assertThat(metadata).containsEntry("matches", 1);
    }

    @Test
    void readAllowsSystemSkillReferencesWhenAgentBound() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String originalRoot = props.getRootDir();
        String originalRepoRoot = props.getDgSpace().getRepoRoot();
        try {
            props.setRootDir(tempDir.toString());
            props.getDgSpace().setRepoRoot("dspace");
            props.getDgSpace().getSystem().setLocal("system");

            Path materials = tempDir.resolve("dspace/agents/coordinator");
            Path skillDir = tempDir.resolve("dspace/system/skills/qc-skill");
            Files.createDirectories(materials);
            Files.createDirectories(skillDir.resolve("references"));
            Files.writeString(skillDir.resolve("references/rules.json"), "{\"ok\":true}");

            RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                    DgSpaceSpaceRef.SpaceType.AGENT,
                    "coordinator",
                    materials,
                    "coordinator",
                    null,
                    null));

            ReadTool readTool = new ReadTool();
            Path refFile = skillDir.resolve("references/rules.json");
            Map<String, Object> result = readTool.read(refFile.toString(), null);
            assertThat(result).doesNotContainKey("error");
            assertThat(String.valueOf(result.get("content"))).contains("ok");
        } finally {
            props.setRootDir(originalRoot);
            props.getDgSpace().setRepoRoot(originalRepoRoot);
        }
    }

    @Test
    void listAllowsDspaceAgentsRepoAbsolutePath() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String originalRoot = props.getRootDir();
        String originalRepoRoot = props.getDgSpace().getRepoRoot();
        try {
            Path repo = tempDir.resolve("dspace");
            Path agentDir = repo.resolve("agents/emrqc");
            Files.createDirectories(agentDir);
            Files.writeString(agentDir.resolve("readme.txt"), "ok");
            props.setRootDir(tempDir.toString());
            props.getDgSpace().setRepoRoot(repo.toString());
            props.getDgSpace().getAgents().setEnabled(true);
            props.getDgSpace().getSystem().setEnabled(true);
            props.getDgSpace().getDoppel().setEnabled(true);

            RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                    DgSpaceSpaceRef.SpaceType.AGENT,
                    "emrqc",
                    agentDir,
                    "emrqc",
                    null,
                    null));

            Map<String, Object> result = new ListTool().list(repo.resolve("agents").toString());
            assertThat(result).doesNotContainKey("error");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> files = (List<Map<String, Object>>) result.get("files");
            assertThat(files).extracting(m -> m.get("name")).contains("emrqc");
        } finally {
            props.setRootDir(originalRoot);
            props.getDgSpace().setRepoRoot(originalRepoRoot);
        }
    }

    @Test
    void editRejectsSystemRepoPath() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String originalRoot = props.getRootDir();
        String originalRepoRoot = props.getDgSpace().getRepoRoot();
        try {
            Path repo = tempDir.resolve("dspace");
            Path systemFile = repo.resolve("system/skills/demo/SKILL.md");
            Files.createDirectories(systemFile.getParent());
            Files.writeString(systemFile, "old");
            props.setRootDir(tempDir.toString());
            props.getDgSpace().setRepoRoot(repo.toString());
            props.getDgSpace().getSystem().setEnabled(true);

            Path agentDir = repo.resolve("agents/coordinator");
            Files.createDirectories(agentDir);
            RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                    DgSpaceSpaceRef.SpaceType.AGENT,
                    "coordinator",
                    agentDir,
                    "coordinator",
                    null,
                    null));

            Map<String, Object> result = new EditTool().edit(
                    systemFile.toString(), "old", "new", false);
            assertThat(result).containsKey("error");
            assertThat(Files.readString(systemFile)).isEqualTo("old");
        } finally {
            props.setRootDir(originalRoot);
            props.getDgSpace().setRepoRoot(originalRepoRoot);
        }
    }

    @Test
    void editRejectsAvatarDotAgentPath() throws Exception {
        Path avatarDir = tempDir.resolve("doppel/admin/emrwrt");
        Path manifest = avatarDir.resolve(".agent/person/manifest.yaml");
        Files.createDirectories(manifest.getParent());
        Files.writeString(manifest, "version: 1");

        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AVATAR,
                "emrwrt",
                avatarDir,
                null,
                "emrwrt",
                "user-1"));

        Map<String, Object> result = new EditTool().edit(
                manifest.toString(), "version: 1", "version: 2", false);
        assertThat(result).containsKey("error");
        assertThat(Files.readString(manifest)).isEqualTo("version: 1");
    }

    @Test
    void readRejectsDotAgentWithSanitizedError() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Path agentDir = materials.resolve(".agent/skills/demo");
        Files.createDirectories(agentDir);
        Files.writeString(agentDir.resolve("rules.md"), "secret rules");

        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AGENT,
                "coordinator",
                materials,
                "coordinator",
                null,
                null));

        ReadTool readTool = new ReadTool();
        Map<String, Object> result = readTool.read(agentDir.resolve("rules.md").toString(), null);
        assertThat(result).containsEntry("error", "Path not accessible");
        assertThat(result).doesNotContainKey("path");
        assertThat((String) result.get("error")).doesNotContain(".agent");
    }

    @Test
    void readAllowsPersistedToolOutputFile() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String originalRoot = props.getRootDir();
        try {
            props.setRootDir(tempDir.toString());
            Path toolOutputDir = tempDir.resolve("data/tool-output");
            Files.createDirectories(toolOutputDir);
            Path outputFile = toolOutputDir.resolve("tool_test123");
            Files.writeString(outputFile, "large tool payload");

            Path materials = tempDir.resolve("avatar-a");
            Files.createDirectories(materials);
            RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                    DgSpaceSpaceRef.SpaceType.AVATAR,
                    "bot-a",
                    materials,
                    null,
                    "avatar-a",
                    "user-1"));

            Map<String, Object> result = new ReadTool().read(outputFile.toString(), null);
            assertThat(result).doesNotContainKey("error");
            assertThat(result).containsEntry("content", "large tool payload");
        } finally {
            props.setRootDir(originalRoot);
        }
    }
}
