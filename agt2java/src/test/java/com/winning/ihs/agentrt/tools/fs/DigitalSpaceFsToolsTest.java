package com.winning.ihs.agentrt.tools.fs;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathGuard;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceRuntimeContext;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceSpaceRef;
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

class DigitalSpaceFsToolsTest {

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

        RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AVATAR,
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

        RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AVATAR,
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

        RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AVATAR,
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

        RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AVATAR,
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

        RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AVATAR,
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
        String originalRepo = props.getDigitalSpace().getRepoRoot();
        boolean agentsEnabled = props.getDigitalSpace().getAgents().isEnabled();
        try {
            props.setRootDir(tempDir.toString());
            props.getDigitalSpace().setRepoRoot("dspace");
            props.getDigitalSpace().getAgents().setEnabled(true);

            Path wspace = tempDir.resolve("dspace/wspace");
            Files.createDirectories(wspace);
            Files.createDirectories(tempDir.resolve("dspace/system/skills"));
            Files.createDirectories(tempDir.resolve("dspace/agents"));
            Files.createDirectories(tempDir.resolve("dspace/doppel"));
            InstanceContext.set(wspace.toString());

            AgentInfo build = AgentInfo.builder().name("build").native_(true).options(Map.of()).build();
            DigitalSpaceRuntimeContext.resolve(build, null).ifPresent(RequestCtx::setDigitalSpaceRef);

            WriteTool tool = new WriteTool();
            Map<String, Object> result = tool.write(wspace.resolve("file-structure.md").toString(), "# doc");
            assertThat(result).doesNotContainKey("error");
            assertThat(Files.readString(wspace.resolve("file-structure.md"))).isEqualTo("# doc");
        } finally {
            props.setRootDir(originalRoot);
            props.getDigitalSpace().setRepoRoot(originalRepo);
            props.getDigitalSpace().getAgents().setEnabled(agentsEnabled);
        }
    }

    @Test
    void readUsesRelativePathUnderMaterialsRoot() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Files.createDirectories(materials);
        Files.writeString(materials.resolve("note.md"), "hello");

        RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AGENT,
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
    void readAllowsSystemSkillReferencesWhenAgentBound() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String originalRoot = props.getRootDir();
        String originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        try {
            props.setRootDir(tempDir.toString());
            props.getDigitalSpace().setRepoRoot("dspace");
            props.getDigitalSpace().getSystem().setLocal("system");

            Path materials = tempDir.resolve("dspace/agents/coordinator");
            Path skillDir = tempDir.resolve("dspace/system/skills/qc-skill");
            Files.createDirectories(materials);
            Files.createDirectories(skillDir.resolve("references"));
            Files.writeString(skillDir.resolve("references/rules.json"), "{\"ok\":true}");

            RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                    DigitalSpaceSpaceRef.SpaceType.AGENT,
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
            props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        }
    }

    @Test
    void listAllowsDspaceAgentsRepoAbsolutePath() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String originalRoot = props.getRootDir();
        String originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        try {
            Path repo = tempDir.resolve("dspace");
            Path agentDir = repo.resolve("agents/emrqc");
            Files.createDirectories(agentDir);
            Files.writeString(agentDir.resolve("readme.txt"), "ok");
            props.setRootDir(tempDir.toString());
            props.getDigitalSpace().setRepoRoot(repo.toString());
            props.getDigitalSpace().getAgents().setEnabled(true);
            props.getDigitalSpace().getSystem().setEnabled(true);
            props.getDigitalSpace().getDoppel().setEnabled(true);

            RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                    DigitalSpaceSpaceRef.SpaceType.AGENT,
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
            props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        }
    }

    @Test
    void editRejectsSystemRepoPath() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String originalRoot = props.getRootDir();
        String originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        try {
            Path repo = tempDir.resolve("dspace");
            Path systemFile = repo.resolve("system/skills/demo/SKILL.md");
            Files.createDirectories(systemFile.getParent());
            Files.writeString(systemFile, "old");
            props.setRootDir(tempDir.toString());
            props.getDigitalSpace().setRepoRoot(repo.toString());
            props.getDigitalSpace().getSystem().setEnabled(true);

            Path agentDir = repo.resolve("agents/coordinator");
            Files.createDirectories(agentDir);
            RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                    DigitalSpaceSpaceRef.SpaceType.AGENT,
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
            props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        }
    }

    @Test
    void editRejectsAvatarDotAgentPath() throws Exception {
        Path avatarDir = tempDir.resolve("doppel/admin/emrwriter");
        Path manifest = avatarDir.resolve(".agent/person/manifest.yaml");
        Files.createDirectories(manifest.getParent());
        Files.writeString(manifest, "version: 1");

        RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AVATAR,
                "emrwriter",
                avatarDir,
                null,
                "emrwriter",
                "user-1"));

        Map<String, Object> result = new EditTool().edit(
                manifest.toString(), "version: 1", "version: 2", false);
        assertThat(result).containsKey("error");
        assertThat(Files.readString(manifest)).isEqualTo("version: 1");
    }

    @Test
    void readUsesSkillReadRootForRelativePaths() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Path skillDir = tempDir.resolve("skills/qc");
        Files.createDirectories(skillDir.resolve("references"));
        Files.writeString(skillDir.resolve("references/rules.json"), "rules");

        RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AGENT,
                "coordinator",
                materials,
                "coordinator",
                null,
                null));
        RequestCtx.setSkillReadRoot(skillDir);

        ReadTool readTool = new ReadTool();
        assertThat(readTool.read("references/rules.json", null)).containsEntry("content", "rules");
    }
}
