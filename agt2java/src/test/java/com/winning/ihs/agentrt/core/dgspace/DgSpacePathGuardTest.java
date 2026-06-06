package com.winning.ihs.agentrt.core.dgspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DgSpacePathGuardTest {

    @Test
    void resolvesRelativePathUnderMaterialsRoot(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("病例.md"), "content");
        Path resolved = DgSpacePathGuard.resolveReadPath("病例.md", root);
        assertThat(resolved).isEqualTo(root.resolve("病例.md").toAbsolutePath().normalize());
    }

    @Test
    void resolvesEmptyPathToMaterialsRoot(@TempDir Path root) {
        Path resolved = DgSpacePathGuard.resolveReadPath("", root);
        assertThat(resolved).isEqualTo(root.toAbsolutePath().normalize());
    }

    @Test
    void rejectsPathEscapingMaterialsRoot(@TempDir Path root) throws Exception {
        Path other = root.getParent().resolve("other");
        Files.createDirectories(other);
        Files.writeString(other.resolve("secret.txt"), "secret");
        assertThatThrownBy(() -> DgSpacePathGuard.resolveReadPath("../other/secret.txt", root))
                .isInstanceOf(DgSpacePathGuard.ForbiddenPathException.class);
    }

    @Test
    void rejectsDotAgentPath(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve(".agent"));
        Files.writeString(root.resolve(".agent/manifest.yaml"), "x: 1");
        assertThatThrownBy(() -> DgSpacePathGuard.resolveReadPath(".agent/manifest.yaml", root))
                .isInstanceOf(DgSpacePathGuard.ForbiddenPathException.class);
    }

    @Test
    void hidesDotAgentWhenListingAgentsRepo(@TempDir Path repo) throws Exception {
        Path agents = repo.resolve("agents");
        Path agentDir = agents.resolve("emrqc");
        Files.createDirectories(agentDir.resolve(".agent"));
        Files.writeString(agentDir.resolve(".agent/agent.md"), "x");
        Files.writeString(agentDir.resolve("note.pdf"), "x");

        assertThat(DgSpacePathGuard.isVisibleListingEntry(agents, agentDir, null)).isTrue();
        assertThat(DgSpacePathGuard.isVisibleListingEntry(agents, agentDir.resolve(".agent"), null)).isFalse();
        assertThat(DgSpacePathGuard.isVisibleListingEntry(agentDir, agentDir.resolve("note.pdf"), agentDir)).isTrue();
    }

    @Test
    void hidesDotAgentFromMaterialsListing(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve(".agent"));
        Files.writeString(root.resolve("doc.pdf"), "x");
        assertThat(DgSpacePathGuard.isVisibleUnderMaterialsRoot(root, root.resolve(".agent"))).isFalse();
        assertThat(DgSpacePathGuard.isVisibleUnderMaterialsRoot(root, root.resolve("doc.pdf"))).isTrue();
    }

    @Test
    void rejectsSiblingAvatarPath(@TempDir Path usersRoot) throws Exception {
        Path avatarA = usersRoot.resolve("avatar-a-repo");
        Path avatarB = usersRoot.resolve("avatar-b-repo");
        Files.createDirectories(avatarA);
        Files.createDirectories(avatarB);
        Files.writeString(avatarB.resolve("secret.pdf"), "b");
        assertThatThrownBy(() ->
                DgSpacePathGuard.resolveReadPath(avatarB.resolve("secret.pdf").toString(), avatarA))
                .isInstanceOf(DgSpacePathGuard.ForbiddenPathException.class);
    }

    @Test
    void writeAllowsUnderMaterialsRoot(@TempDir Path root) throws Exception {
        Path materials = root.resolve("avatar-a");
        Files.createDirectories(materials);
        Path cwd = root.resolve("session-workspace");
        Files.createDirectories(cwd);
        Path resolved = DgSpacePathGuard.resolveWritePath("note.txt", cwd, materials);
        assertThat(resolved).isEqualTo(materials.resolve("note.txt").toAbsolutePath().normalize());
    }

    @Test
    void writeRejectsPathOutsideMaterialsRoot(@TempDir Path root) throws Exception {
        Path materials = root.resolve("avatar-a");
        Path cwd = root.resolve("session-workspace");
        Files.createDirectories(materials);
        Files.createDirectories(cwd);
        assertThatThrownBy(() ->
                DgSpacePathGuard.resolveWritePath(cwd.resolve("note.txt").toString(), cwd, materials))
                .isInstanceOf(DgSpacePathGuard.ForbiddenPathException.class)
                .hasMessageContaining("outside digital space");
    }

    @Test
    void writeRejectsDotAgentUnderMaterials(@TempDir Path root) throws Exception {
        Path materials = root.resolve("avatar-a");
        Files.createDirectories(materials.resolve(".agent"));
        Path cwd = root.resolve("session-workspace");
        assertThatThrownBy(() ->
                DgSpacePathGuard.resolveWritePath(".agent/x.yaml", cwd, materials))
                .isInstanceOf(DgSpacePathGuard.ForbiddenPathException.class);
    }

    @Test
    void writeAllowsCwdWhenMaterialsNotBound(@TempDir Path root) throws Exception {
        Path cwd = root.resolve("session-workspace");
        Files.createDirectories(cwd);
        Path resolved = DgSpacePathGuard.resolveWritePath("note.txt", cwd, null);
        assertThat(resolved).isEqualTo(cwd.resolve("note.txt").toAbsolutePath().normalize());
    }
}
