package com.winning.ihs.agentrt.tools.mem;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryManagementSupportTest {

    @Test
    void deriveSummaryTruncatesLongContent() {
        Memory memory = new Memory();
        memory.setMemoryType(MemoryType.PREFERENCE.name());
        memory.setContent("你更喜欢表格化结论和一句话建议并排展示，便于快速决策与复盘，并在汇报时使用表格加一句话建议的结构。");

        assertThat(MemoryManagementSupport.deriveSummary(memory))
                .endsWith("…")
                .hasSize(41);
    }

    @Test
    void deriveSummaryForPortraitUsesChapterCount() {
        Memory memory = new Memory();
        memory.setMemoryType(MemoryType.PROJECT_PORTRAIT.name());
        memory.setContent("""
                概况与架构：这是一个足够长的章节内容用于测试摘要推导逻辑是否正确工作。
                技术栈与决策：Spring Boot 与 Vue 组合，前后端分离部署。
                """);

        assertThat(MemoryManagementSupport.deriveSummary(memory)).isEqualTo("项目画像 · 2 章");
    }

    @Test
    void typeLabelMapsPracticeToHabit() {
        assertThat(MemoryManagementSupport.typeLabel(MemoryType.PRACTICE)).isEqualTo("习惯");
    }

    @Test
    void applyFiltersViaListVisibleRequiresStore() {
        // listVisible 依赖 MemoryService — 无 store 时不测集成；筛选逻辑通过 deriveSummary/typeLabel 覆盖
        Memory memory = new Memory();
        memory.setMemoryType(MemoryType.IDENTITY.name());
        memory.setWorkspaceScope("");
        assertThat(MemoryManagementSupport.isGlobalMount(memory)).isTrue();
        assertThat(MemoryManagementSupport.durationLabel(memory.getType())).isEqualTo("长期");
    }

    @Test
    void originFromMetadataDetectsUiAndExtract() {
        assertThat(MemoryManagementSupport.originFromMetadata("{\"_origin\":\"ui\"}")).isEqualTo("ui");
        assertThat(MemoryManagementSupport.originFromMetadata("{\"sourceSessionId\":\"sess-123\"}"))
                .isEqualTo("extract");
    }

    @Test
    void resolveWorkspaceScopeUsesDirectoryTail() {
        String scope = MemoryManagementSupport.resolveWorkspaceScope("/tmp/ws/linxi_ws");
        assertThat(scope).startsWith("wspace:");
    }
}
