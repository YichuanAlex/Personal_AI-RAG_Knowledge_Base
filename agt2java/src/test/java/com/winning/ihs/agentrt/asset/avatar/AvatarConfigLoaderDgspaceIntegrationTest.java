package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.asset.space.DgspaceTestSupport;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** 针对仓库内真实 {@code doppel/admin} v2 bundle 的加载冒烟。 */
class AvatarConfigLoaderDgspaceIntegrationTest {

    @Test
    void loadsAllAdminAvatarsFromAgentMdBundle() {
        Path adminRepo = DgspaceTestSupport.repoRoot().resolve("doppel/admin");
        Assumptions.assumeTrue(Files.isDirectory(adminRepo));

        try (DgspaceTestSupport.Session ignored = DgspaceTestSupport.open()) {
            List<AvatarInfo> avatars = AvatarConfigLoader.loadAvatars(adminRepo, "admin");
            Map<String, AvatarInfo> byDir = avatars.stream()
                    .collect(Collectors.toMap(AvatarInfo::getAvatarDir, a -> a, (a, b) -> a));

            assertThat(byDir.keySet())
                    .containsExactlyInAnyOrder("emrwrt", "emolin", "ldrone", "lngtwo", "fundfl", "riskct");

            AvatarInfo emrwrt = byDir.get("emrwrt");
            assertThat(emrwrt.getName()).isEqualTo("1780394157720909");
            assertThat(emrwrt.getDisplayName()).isEqualTo("病历书写");
            assertThat(emrwrt.getSteps()).isEqualTo(30);
            assertThat(emrwrt.getPrompt()).contains("## 身份设定").contains("病历书写助手");
            assertThat(emrwrt.getPrompt()).contains("## 用户画像").contains("当前医生");
            assertThat(emrwrt.getPrompt()).contains("## 灵魂文件").contains("专业、谨慎");
            assertThat(emrwrt.getPrompt()).contains("## 行为准则").contains("emrwrt_xml_parse");
            assertThat(emrwrt.getAvatarUrl()).startsWith("/agentrt/dgspace/asset?path=");

            AvatarInfo emolin = byDir.get("emolin");
            assertThat(emolin.getName()).isEqualTo("seat-emolin");
            assertThat(emolin.getDisplayName()).isEqualTo("情绪主线席");
            assertThat(emolin.getPrompt()).contains("情绪主线席").contains("主线预测");
            assertThat(emolin.getAvatarUrl()).contains("emolin");

            for (String id : List.of("ldrone", "lngtwo", "fundfl", "riskct")) {
                AvatarInfo info = byDir.get(id);
                assertThat(info.getPrompt()).contains("## 灵魂文件");
                assertThat(info.getPrompt()).contains("## 用户画像");
                assertThat(info.getPrompt()).contains("## 行为准则");
            }
        }
    }
}
