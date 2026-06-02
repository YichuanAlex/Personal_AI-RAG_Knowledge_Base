package com.winning.ihs.agentrt.core.avatar;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceSpaceRef;
import com.winning.ihs.agentrt.core.memory.MemorySource;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AvatarMemoryConflictPolicyTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
    }

    @Test
    void promptBlockContainsPriorityRules() {
        assertThat(AvatarMemoryConflictPolicy.promptBlock())
                .contains("<conflict-policy>")
                .contains("AGENTS")
                .contains("IDENTITY");
    }

    @Test
    void filtersDuplicateUserPreferenceFromPreload() {
        String baseline = "## 用户画像\n\n偏好正式语气";
        Memory duplicate = memory("m1", MemoryType.USER_PREFERENCE, MemorySource.ACTIVE, "偏好正式语气", 0.9);
        Memory unique = memory("m2", MemoryType.USER_PREFERENCE, MemorySource.ACTIVE, "称呼用户为张医生", 0.9);

        List<Memory> filtered = AvatarMemoryConflictPolicy.filterPreload(
                List.of(duplicate, unique), baseline);

        assertThat(filtered).extracting(Memory::getId).containsExactly("m2");
    }

    @Test
    void filtersPassiveLowConfidenceUserIdentity() {
        String baseline = "## 身份设定\n\n患者随访分身";
        Memory passive = memory("m1", MemoryType.USER_IDENTITY, MemorySource.PASSIVE, "用户是 E2E Tester", 0.7);
        passive.setUpdatedAt(System.currentTimeMillis() - 90L * 24 * 60 * 60 * 1000);

        assertThat(AvatarMemoryConflictPolicy.includeInPreload(passive, baseline)).isFalse();
    }

    @Test
    void keepsProjectFactEvenWithBaseline() {
        String baseline = "## 行为规则\n\n禁止编造检验结果";
        Memory fact = memory("m1", MemoryType.PROJECT_FACT, MemorySource.PASSIVE, "上次随访日期 2026-01-01", 0.7);

        assertThat(AvatarMemoryConflictPolicy.includeInPreload(fact, baseline)).isTrue();
    }

    @Test
    void rejectsWriteDuplicatingBaseline() {
        String baseline = "## 人格与表达方式\n\n温和、结构化";
        assertThat(AvatarMemoryConflictPolicy.shouldRejectWrite(
                MemoryType.USER_PREFERENCE, "温和、结构化", baseline)).isTrue();
        assertThat(AvatarMemoryConflictPolicy.shouldRejectWrite(
                MemoryType.PROJECT_FACT, "温和、结构化", baseline)).isFalse();
    }

    @Test
    void resolveBaselinePromptNullWhenNotAvatarSpace() {
        RequestCtx.setCurrent("s1", "u1", null);
        RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AGENT,
                "coordinator",
                tempDir,
                "coordinator",
                null,
                null));

        assertThat(AvatarMemoryConflictPolicy.resolveBaselinePrompt()).isNull();
    }

    private static Memory memory(String id, MemoryType type, MemorySource source, String content, double confidence) {
        Memory m = new Memory();
        m.setId(id);
        m.setPath("memory/2026-05-30-" + id);
        m.setContent(content);
        m.setType(type);
        m.setSource(source.name());
        m.setConfidence(confidence);
        m.setUpdatedAt(System.currentTimeMillis());
        return m;
    }
}
