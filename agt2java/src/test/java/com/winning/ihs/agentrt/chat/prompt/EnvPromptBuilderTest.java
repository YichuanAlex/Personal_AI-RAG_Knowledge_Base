package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.space.WorkspaceRef;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class EnvPromptBuilderTest {

    @TempDir
    Path temp;

    private Path frontend;
    private Path materials;

    @BeforeEach
    void setUp() throws Exception {
        frontend = temp.resolve("frontend_ws");
        materials = temp.resolve("materials");
        Files.createDirectories(frontend);
        Files.createDirectories(materials);
        RequestCtx.setCurrent("ses_env", "u1", null);
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
        InstanceContext.clear();
    }

    @Test
    void envShowsFrontendCwdAndMaterialsWorkspaceForBoundAgent() {
        // 前端工作空间先入 InstanceContext，并在 bind 前捕获
        InstanceContext.set(frontend.toString());
        RequestCtx.captureSessionDirectory();
        // bind 后 InstanceContext 被物料根覆盖
        InstanceContext.set(materials.toString());
        RequestCtx.setDgSpaceRef(new WorkspaceRef(WorkspaceRef.SpaceType.AGENT, "mdtms", materials, "mdtms", null, "u1"));

        String env = EnvPromptBuilder.BLOCK.buildOrEmpty(
                new SysPromptContext(null, "glm-5.1", null, null));

        assertThat(env).contains("cwd: " + frontend.toAbsolutePath().normalize().toString());
        assertThat(env).contains("materials_workspace: " + materials.toAbsolutePath().normalize().toString());
    }

    @Test
    void envShowsOnlyCwdWhenMaterialsEqualsFrontend() {
        // build 智能体：materialsRoot == 前端工作空间，不重复列 materials_workspace
        InstanceContext.set(frontend.toString());
        RequestCtx.captureSessionDirectory();
        RequestCtx.setDgSpaceRef(new WorkspaceRef(WorkspaceRef.SpaceType.AGENT, "build", frontend, "build", null, "u1"));

        String env = EnvPromptBuilder.BLOCK.buildOrEmpty(
                new SysPromptContext(null, "glm-5.1", null, null));

        assertThat(env).contains("cwd: " + frontend.toAbsolutePath().normalize().toString());
        assertThat(env).doesNotContain("materials_workspace:");
    }
}
