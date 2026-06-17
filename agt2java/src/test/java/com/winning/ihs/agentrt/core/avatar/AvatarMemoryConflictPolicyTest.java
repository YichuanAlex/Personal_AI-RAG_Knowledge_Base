package com.winning.ihs.agentrt.core.avatar;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceSpaceRef;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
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
        Memory duplicate = memory("1", MemoryType.PREFERENCE, "偏好正式语气", 0.9);
        Memory unique = memory("2", MemoryType.PREFERENCE, "称呼用户为张医生", 0.9);

        List<Memory> filtered = AvatarMemoryConflictPolicy.filterPreload(
                List.of(duplicate, unique), baseline);

        assertThat(filtered).extracting(Memory::getId).containsExactly("2");
    }

    @Test
    void keepsProjectJournalEvenWithBaseline() {
        String baseline = "## 行为规则\n\n禁止编造检验结果";
        Memory fact = memory("1", MemoryType.PROJECT_JOURNAL, "上次随访日期 2026-01-01", 0.7);

        assertThat(AvatarMemoryConflictPolicy.includeInPreload(fact, baseline)).isTrue();
    }

    @Test
    void rejectsWriteDuplicatingBaseline() {
        String baseline = "## 人格与表达方式\n\n温和、结构化";
        assertThat(AvatarMemoryConflictPolicy.shouldRejectWrite(
                MemoryType.PREFERENCE, "温和、结构化", baseline)).isTrue();
        assertThat(AvatarMemoryConflictPolicy.shouldRejectWrite(
                MemoryType.PROJECT_JOURNAL, "温和、结构化", baseline)).isFalse();
    }

    @Test
    void resolveBaselinePromptNullWhenNotAvatarSpace() {
        RequestCtx.setCurrent("s1", "u1", null);
        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AGENT,
                "coordinator",
                tempDir,
                "coordinator",
                null,
                null));

        assertThat(AvatarMemoryConflictPolicy.resolveBaselinePrompt()).isNull();
    }

    private static Memory memory(String id, MemoryType type, String content, double confidence) {
        Memory m = new Memory();
        m.setId(id);
        m.setWorkspaceScope("test-scope");
        m.setContent(content);
        m.setType(type);
        m.setConfidence(confidence);
        m.setUpdatedAt(Instant.now());
        return m;
    }
}
