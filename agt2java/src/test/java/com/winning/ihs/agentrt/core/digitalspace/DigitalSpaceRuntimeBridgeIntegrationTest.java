package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.tools.fs.ListTool;
import com.winning.ihs.agentrt.tools.fs.ReadTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DigitalSpaceRuntimeBridgeIntegrationTest {

    @TempDir
    Path usersRoot;

    @BeforeEach
    void setUp() {
        RequestCtx.setCurrent("session-1", "user-1", null);
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
    }

    @Test
    void avatarACannotReadAvatarBOrResource() throws Exception {
        Path avatarA = usersRoot.resolve("avatar-a-repo");
        Path avatarB = usersRoot.resolve("avatar-b-repo");
        Path resource = usersRoot.resolve("resource/skills/x");
        Files.createDirectories(avatarA);
        Files.createDirectories(avatarB);
        Files.createDirectories(resource);
        Files.writeString(avatarA.resolve("A.pdf"), "a");
        Files.writeString(avatarB.resolve("B.pdf"), "b");
        Files.writeString(resource.resolve("SKILL.md"), "skill");

        RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AVATAR,
                "bot-a",
                avatarA,
                null,
                "avatar-a-repo",
                "user-1"));

        ListTool listTool = new ListTool();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> listed = (List<Map<String, Object>>) listTool.list(null).get("files");
        assertThat(listed).extracting(m -> m.get("name")).containsExactly("A.pdf");

        ReadTool readTool = new ReadTool();
        assertThat(readTool.read(avatarB.resolve("B.pdf").toString(), null)).containsKey("error");
        assertThat(readTool.read(resource.resolve("SKILL.md").toString(), null)).containsKey("error");
        assertThat(readTool.read("A.pdf", null)).containsEntry("content", "a");
    }
}
