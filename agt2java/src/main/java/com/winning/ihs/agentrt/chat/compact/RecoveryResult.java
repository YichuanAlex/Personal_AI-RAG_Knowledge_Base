package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;

/**
    * 恢复结果 — L4 摘要后恢复管道的输出封装
    * <p>
    * 包含五步恢复的所有片段，以及合并后的恢复文本：
    * ① 文件恢复片段
    * ② Skill 恢复片段
    * ③ 计划恢复片段
    * ④ 记忆恢复片段列表
    * ⑤ 状态重置标记
    * <p>
    * 核心输出字段：
    * - recoveredMessages: 压缩消息 + 恢复注入后的最终消息列表
    * - recoveryBlock: 合并后的 XML-like 恢复注入文本
    * - success: 恢复管道是否成功执行
 */
public class RecoveryResult {

    /** 压缩消息 + 恢复注入后的最终消息列表 */
    private final List<ChatMessage> recoveredMessages;

    /** 合并后的恢复注入文本（XML-like 格式） */
    private final String recoveryBlock;

    /** 恢复管道是否成功执行 */
    private final boolean success;

    /** 文件恢复块（XML-like 格式） */
    private final String fileBlock;

    /** Skill 恢复块 */
    private final String skillBlock;

    /** 计划恢复块 */
    private final String planBlock;

    /** 记忆恢复片段列表 */
    private final List<String> memoryFragments;

    /**
        * 构造恢复结果
        * @param recoveredMessages 压缩消息 + 恢复注入后的最终消息列表
        * @param recoveryBlock     合并后的恢复注入文本
        * @param success           恢复管道是否成功执行
        * @param fileBlock         文件恢复块
        * @param skillBlock        Skill 恢复块
        * @param planBlock         计划恢复块
        * @param memoryFragments   记忆恢复片段列表
     */
    public RecoveryResult(List<ChatMessage> recoveredMessages, String recoveryBlock,
                          boolean success, String fileBlock, String skillBlock,
                          String planBlock, List<String> memoryFragments) {
        this.recoveredMessages = recoveredMessages != null ? recoveredMessages : List.of();
        this.recoveryBlock = recoveryBlock != null ? recoveryBlock : "";
        this.success = success;
        this.fileBlock = fileBlock != null ? fileBlock : "";
        this.skillBlock = skillBlock != null ? skillBlock : "";
        this.planBlock = planBlock != null ? planBlock : "";
        this.memoryFragments = memoryFragments != null ? memoryFragments : List.of();
    }

    // ===== getters =====

    public List<ChatMessage> getRecoveredMessages() {
        return recoveredMessages;
    }

    public String getRecoveryBlock() {
        return recoveryBlock;
    }

    public boolean isSuccess() {
        return success;
    }

    public String getFileBlock() {
        return fileBlock;
    }

    public String getSkillBlock() {
        return skillBlock;
    }

    public String getPlanBlock() {
        return planBlock;
    }

    public List<String> getMemoryFragments() {
        return memoryFragments;
    }

    /**
        * 将所有恢复片段合并为完整的注入文本
        * <p>
        * 等同于 recoveryBlock，提供向后兼容的访问方式
        * @return 合并后的注入文本
     */
    public String combineAll() {
        return recoveryBlock;
    }
}