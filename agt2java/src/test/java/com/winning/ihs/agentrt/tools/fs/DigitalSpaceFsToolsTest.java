package com.winning.ihs.agentrt.tools.fs;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathGuard;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceSpaceRef;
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
    void writeRejectsMaterialsRoot() throws Exception {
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
        Map<String, Object> result = tool.write(materials.resolve("bad.txt").toString(), "x");
        assertThat(result).containsKey("error");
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
}
