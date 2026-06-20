package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.DgSpaceAssetUrl;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DgSpaceAssetUrlTest {

    @Test
    void resolveRelativeAvatarPath() {
        Path repoRoot = DgSpacePaths.repoRoot(AgentRTProp.INSTANCE).toAbsolutePath().normalize();
        Path workspace = repoRoot.resolve("doppel/admin/emolin");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(workspace.resolve(".agent/person/avatar.svg")));
        String url = DgSpaceAssetUrl.resolve(workspace, ".agent/person/avatar.svg");
        assertThat(url).startsWith(DgSpaceAssetUrl.API_PREFIX + "?path=");
        assertThat(url).contains("emolin");
    }

    @Test
    void resolveAbsoluteHttpUrlUnchanged() {
        String raw = "https://example.com/a.png";
        assertThat(DgSpaceAssetUrl.resolve(Path.of("/x"), raw)).isEqualTo(raw);
    }

    @Test
    void applyAppearanceToAvatarMeta() {
        Map<String, Object> meta = new java.util.LinkedHashMap<>();
        Path repoRoot = DgSpacePaths.repoRoot(AgentRTProp.INSTANCE).toAbsolutePath().normalize();
        Path workspace = repoRoot.resolve("agents/stkhds");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(workspace.resolve(".agent/person/avatar.svg")));
        DgSpaceAssetUrl.applyAppearanceToAvatarMeta(
                meta,
                workspace,
                Map.of("avatar_url", ".agent/person/avatar.svg"));
        assertThat(meta.get("avatarUrl")).asString().startsWith(DgSpaceAssetUrl.API_PREFIX);
    }
}
