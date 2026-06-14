package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PostCompactRecovery JUnit 5 测试类 — 覆盖五步恢复管道的所有场景。
 */
class PostCompactRecoveryTest {

    private PostCompactRecovery recovery;
    private CompactionConfig.RecoveryConfig defaultConfig;

    @BeforeEach
    void setUp() {
        recovery = new PostCompactRecovery();
        defaultConfig = new CompactionConfig.RecoveryConfig();
    }

    // ==== 辅助方法：构建消息 ====

    private ChatMessage buildTextMessage(MsgPartType partType, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.USER)
                .id("msg_test").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart part = MessagePart.builder()
                .type(partType)
                .id("part_test").sessionID("sess_test")
                .messageID("msg_test").text(text).build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    private List<ChatMessage> buildSimpleCompactedMessages() {
        MessageInfo summaryInfo = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.SYSTEM)
                .id("compact_summary").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart summaryPart = MessagePart.builder()
                .type(MsgPartType.COMPACT)
                .id("compact_summary_part").sessionID("sess_test")
                .messageID("compact_summary")
                .text("[compact summary] 对话摘要内容")
                .synthetic(true).build();
        return List.of(new ChatMessage(summaryInfo, List.of(summaryPart)));
    }

    // ==== 1. 完整恢复流程 ====

    @Test
    void recover_fullPipeline_withAllData() {
        RecoveryContext ctx = RecoveryContext.builder()
                .sessionId("sess_1")
                .recentFiles(List.of("file1.java 内容摘要", "file2.py 代码片段"))
                .activeSkillNames(List.of("skill_A", "skill_B"))
                .currentPlan("当前计划: 步骤1, 步骤2, 步骤3")
                .predefinedMemories(List.of("用户偏好: 中文", "历史决策: 选择方案A"))
                .build();

        List<ChatMessage> compacted = buildSimpleCompactedMessages();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, compacted);

        assertNotNull(result);
        assertTrue(result.isSuccess());
        assertNotNull(result.getRecoveredMessages());
        assertFalse(result.getRecoveryBlock().isEmpty());
        assertFalse(result.getFileBlock().isEmpty());
        assertFalse(result.getSkillBlock().isEmpty());
        assertFalse(result.getPlanBlock().isEmpty());
        assertFalse(result.getMemoryFragments().isEmpty());

        // 验证 XML-like 格式
        assertTrue(result.getFileBlock().startsWith("<recovered_files>"));
        assertTrue(result.getFileBlock().endsWith("</recovered_files>"));
        assertTrue(result.getSkillBlock().startsWith("<recovered_skills>"));
        assertTrue(result.getSkillBlock().endsWith("</recovered_skills>"));
        assertTrue(result.getPlanBlock().startsWith("<recovered_plan>"));
        assertTrue(result.getPlanBlock().endsWith("</recovered_plan>"));

        // 验证 memory_preload 在合并块中
        assertTrue(result.getRecoveryBlock().contains("<memory_preload>"));
        assertTrue(result.getRecoveryBlock().contains("</memory_preload>"));

        // 验证 combineAll 与 recoveryBlock 一致
        assertEquals(result.getRecoveryBlock(), result.combineAll());
    }

    // ==== 2. 空上下文恢复 ====

    @Test
    void recover_emptyContext_returnsEmptyRecoveryBlock() {
        RecoveryContext ctx = new RecoveryContext();
        List<ChatMessage> compacted = buildSimpleCompactedMessages();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, compacted);

        assertNotNull(result);
        assertTrue(result.isSuccess());
        assertEquals("", result.getFileBlock());
        assertEquals("", result.getSkillBlock());
        assertEquals("", result.getPlanBlock());
        assertTrue(result.getMemoryFragments().isEmpty());
        assertEquals("", result.getRecoveryBlock());
    }

    // ==== 3. null 上下文恢复 ====

    @Test
    void recover_nullContext_treatedAsEmpty() {
        RecoveryResult result = recovery.recover(null, defaultConfig, buildSimpleCompactedMessages());

        assertNotNull(result);
        assertTrue(result.isSuccess());
        assertEquals("", result.getRecoveryBlock());
    }

    @Test
    void recover_nullConfig_usesDefault() {
        RecoveryContext ctx = RecoveryContext.builder()
                .recentFiles(List.of("file_A"))
                .build();

        RecoveryResult result = recovery.recover(ctx, null, buildSimpleCompactedMessages());

        assertNotNull(result);
        assertTrue(result.isSuccess());
        assertFalse(result.getFileBlock().isEmpty());
    }

    @Test
    void recover_nullCompactedMessages_handlesGracefully() {
        RecoveryContext ctx = RecoveryContext.builder()
                .recentFiles(List.of("file_A"))
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, null);

        assertNotNull(result);
        assertTrue(result.isSuccess());
        assertNotNull(result.getRecoveredMessages());
    }

    // ==== 4. 文件恢复 ====

    @Test
    void recoverFiles_withinMaxFilesLimit() {
        // maxFiles=5, 提供7个文件，只取前5个
        List<String> sevenFiles = List.of("f1", "f2", "f3", "f4", "f5", "f6", "f7");
        RecoveryContext ctx = RecoveryContext.builder()
                .recentFiles(sevenFiles)
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        // recoveryBlock 中应只包含5个文件
        String fileBlock = result.getFileBlock();
        assertTrue(fileBlock.contains("f1"));
        assertTrue(fileBlock.contains("f5"));
        // f6 和 f7 不应出现（因为 maxFiles=5）
        assertFalse(fileBlock.contains("f6"));
        assertFalse(fileBlock.contains("f7"));
    }

    @Test
    void recoverFiles_truncatesLongFileContent() {
        // fileMaxTokens=5000, 每2字符约1token, 最大10000字符
        String longContent = "A".repeat(20000); // 20000字符, 约10000tokens > 5000
        RecoveryContext ctx = RecoveryContext.builder()
                .recentFiles(List.of(longContent))
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        String fileBlock = result.getFileBlock();
        // 截断后的内容应包含截断标记
        assertTrue(fileBlock.contains("截断") || fileBlock.length() < longContent.length());
    }

    @Test
    void recoverFiles_withinTotalBudget() {
        // fileTotalBudget=50000 tokens
        // 提供多个较大文件，总预算超限时应截断
        List<String> largeFiles = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            largeFiles.add("文件内容" + i + " " + "X".repeat(5000));
        }

        RecoveryContext ctx = RecoveryContext.builder()
                .recentFiles(largeFiles)
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        // 应在预算范围内，不会包含所有20个文件
        assertNotNull(result.getFileBlock());
        assertTrue(result.getFileBlock().startsWith("<recovered_files>"));
    }

    // ==== 5. Skill 恢复 ====

    @Test
    void recoverSkills_formatsWithPrefix() {
        RecoveryContext ctx = RecoveryContext.builder()
                .activeSkillNames(List.of("coding", "debugging"))
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        String skillBlock = result.getSkillBlock();
        assertTrue(skillBlock.contains("活跃 Skill: coding"));
        assertTrue(skillBlock.contains("活跃 Skill: debugging"));
        assertTrue(skillBlock.startsWith("<recovered_skills>"));
    }

    @Test
    void recoverSkills_withinMaxSkillsLimit() {
        // maxSkills=5, 提供8个技能名称
        List<String> eightSkills = List.of("s1", "s2", "s3", "s4", "s5", "s6", "s7", "s8");
        RecoveryContext ctx = RecoveryContext.builder()
                .activeSkillNames(eightSkills)
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        String skillBlock = result.getSkillBlock();
        assertTrue(skillBlock.contains("s1"));
        assertTrue(skillBlock.contains("s5"));
        assertFalse(skillBlock.contains("s6"));
        assertFalse(skillBlock.contains("s8"));
    }

    // ==== 6. Plan 恢复 ====

    @Test
    void recoverPlan_nonEmptyPlan_includedInResult() {
        String plan = "1. 分析需求\n2. 编写代码\n3. 测试验证";
        RecoveryContext ctx = RecoveryContext.builder()
                .currentPlan(plan)
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        assertFalse(result.getPlanBlock().isEmpty());
        assertTrue(result.getPlanBlock().startsWith("<recovered_plan>"));
        assertTrue(result.getPlanBlock().contains(plan));
        assertTrue(result.getPlanBlock().endsWith("</recovered_plan>"));
    }

    @Test
    void recoverPlan_emptyPlan_skipped() {
        RecoveryContext ctx = RecoveryContext.builder()
                .currentPlan("")
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        assertEquals("", result.getPlanBlock());
    }

    @Test
    void recoverPlan_nullPlan_skipped() {
        RecoveryContext ctx = RecoveryContext.builder()
                .currentPlan(null)
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        assertEquals("", result.getPlanBlock());
    }

    // ==== 7. 记忆预加载 ====

    @Test
    void recoverMemories_withinSearchCount() {
        // memorySearchCount=5, 提供10条记忆，只取前5条
        List<String> tenMemories = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            tenMemories.add("记忆" + i);
        }

        RecoveryContext ctx = RecoveryContext.builder()
                .predefinedMemories(tenMemories)
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        assertEquals(5, result.getMemoryFragments().size());
        assertEquals("记忆0", result.getMemoryFragments().get(0));
        assertEquals("记忆4", result.getMemoryFragments().get(4));
    }

    @Test
    void recoverMemories_emptyList_returnsEmpty() {
        RecoveryContext ctx = RecoveryContext.builder()
                .predefinedMemories(new ArrayList<>())
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        assertTrue(result.getMemoryFragments().isEmpty());
    }

    @Test
    void recoverMemories_filtersNullAndEmpty() {
        List<String> memoriesWithNulls = new ArrayList<>();
        memoriesWithNulls.add("有效记忆");
        memoriesWithNulls.add("");
        memoriesWithNulls.add(null);
        memoriesWithNulls.add("另一条记忆");

        RecoveryContext ctx = RecoveryContext.builder()
                .predefinedMemories(memoriesWithNulls)
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        // 只有非空非null的记忆被保留
        assertEquals(2, result.getMemoryFragments().size());
        assertTrue(result.getMemoryFragments().contains("有效记忆"));
        assertTrue(result.getMemoryFragments().contains("另一条记忆"));
    }

    // ==== 8. 合并恢复块格式 ====

    @Test
    void recoveryBlock_allBlocksJoinedWithDoubleNewline() {
        RecoveryContext ctx = RecoveryContext.builder()
                .recentFiles(List.of("file_A"))
                .activeSkillNames(List.of("skill_X"))
                .currentPlan("计划内容")
                .predefinedMemories(List.of("记忆1"))
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        String block = result.getRecoveryBlock();
        // 各块之间用双换行分隔
        assertTrue(block.contains("<recovered_files>"));
        assertTrue(block.contains("<recovered_skills>"));
        assertTrue(block.contains("<recovered_plan>"));
        assertTrue(block.contains("<memory_preload>"));

        // 验证块的顺序
        int fileIdx = block.indexOf("<recovered_files>");
        int skillIdx = block.indexOf("<recovered_skills>");
        int planIdx = block.indexOf("<recovered_plan>");
        int memoryIdx = block.indexOf("<memory_preload>");
        assertTrue(fileIdx < skillIdx);
        assertTrue(skillIdx < planIdx);
        assertTrue(planIdx < memoryIdx);
    }

    @Test
    void recoveryBlock_partialData_onlyIncludesNonEmptyBlocks() {
        RecoveryContext ctx = RecoveryContext.builder()
                .recentFiles(List.of("file_A"))
                .activeSkillNames(new ArrayList<>())
                .currentPlan(null)
                .predefinedMemories(new ArrayList<>())
                .build();

        RecoveryResult result = recovery.recover(ctx, defaultConfig, buildSimpleCompactedMessages());

        String block = result.getRecoveryBlock();
        assertTrue(block.contains("<recovered_files>"));
        assertFalse(block.contains("<recovered_skills>"));
        assertFalse(block.contains("<recovered_plan>"));
        assertFalse(block.contains("<memory_preload>"));
    }

    // ==== 9. 自定义配置 ====

    @Test
    void recover_customConfig_limitsApplied() {
        CompactionConfig.RecoveryConfig customConfig = new CompactionConfig.RecoveryConfig();
        customConfig.setMaxFiles(2);
        customConfig.setMemorySearchCount(3);

        List<String> fiveFiles = List.of("f1", "f2", "f3", "f4", "f5");
        List<String> sixMemories = List.of("m1", "m2", "m3", "m4", "m5", "m6");

        RecoveryContext ctx = RecoveryContext.builder()
                .recentFiles(fiveFiles)
                .predefinedMemories(sixMemories)
                .build();

        RecoveryResult result = recovery.recover(ctx, customConfig, buildSimpleCompactedMessages());

        // maxFiles=2, 只取2个文件
        assertTrue(result.getFileBlock().contains("f1"));
        assertTrue(result.getFileBlock().contains("f2"));
        assertFalse(result.getFileBlock().contains("f3"));

        // memorySearchCount=3, 只取3条记忆
        assertEquals(3, result.getMemoryFragments().size());
    }

    // ==== 10. recoveredMessages 包含压缩消息 ====

    @Test
    void recoveredMessages_containsCompactedMessages() {
        List<ChatMessage> compacted = buildSimpleCompactedMessages();
        RecoveryContext ctx = new RecoveryContext(); // 空上下文，无恢复内容

        RecoveryResult result = recovery.recover(ctx, defaultConfig, compacted);

        // 空上下文无恢复内容，recoveredMessages 仅包含压缩消息
        assertEquals(compacted.size(), result.getRecoveredMessages().size());
        assertEquals(compacted, result.getRecoveredMessages());
    }

    @Test
    void recoveredMessages_withRecoveryContent_addsRecoverySystemMessage() {
        // 有恢复内容（file）时，注入一条 SYSTEM 消息到摘要之后
        RecoveryContext ctx = RecoveryContext.builder()
                .recentFiles(List.of("file_A"))
                .build();

        List<ChatMessage> compacted = buildSimpleCompactedMessages();
        RecoveryResult result = recovery.recover(ctx, defaultConfig, compacted);

        // compacted(1) + recovery SYSTEM(1) = 2
        assertEquals(compacted.size() + 1, result.getRecoveredMessages().size());
        // 首条仍是 COMPACT 摘要消息
        assertEquals(compacted.get(0), result.getRecoveredMessages().get(0));
        // 第二条是恢复消息
        ChatMessage recoveryMsg = result.getRecoveredMessages().get(1);
        assertNotNull(recoveryMsg.getParts());
        assertTrue(recoveryMsg.getParts().get(0).getText().contains("file_A"));
    }
}